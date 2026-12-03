package com.skyNet.service;

import com.skyNet.model.User;
import com.skyNet.repository.OccurrenceRepository;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.http.ContentStreamProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

@Service
public class OccurrenceVideoService {
    private static final Logger LOG = LoggerFactory.getLogger(OccurrenceVideoService.class);
    private static final String VIDEO_TYPE = "video/mp4";
    private static final Pattern BYTE_RANGE = Pattern.compile("bytes=(?:[0-9]{1,19}-[0-9]{0,19}|-[0-9]{1,19})");

    private final OccurrenceRepository occurrences;
    private final String bucket;
    private final String kmsKey;
    private final S3Client s3;

    @Autowired
    public OccurrenceVideoService(OccurrenceRepository occurrences,
                                  @Value("${SKYNET_VIDEO_BUCKET:}") String bucket,
                                  @Value("${SKYNET_VIDEO_REGION:}") String region,
                                  @Value("${SKYNET_VIDEO_KMS_KEY_ARN:}") String kmsKey,
                                  @Value("${api.security.toker.secret}") String jwtSecret) {
        this(occurrences, bucket, kmsKey, createClient(bucket, region, kmsKey, jwtSecret));
    }

    OccurrenceVideoService(OccurrenceRepository occurrences, String bucket, String kmsKey, S3Client s3) {
        this.occurrences = occurrences;
        this.bucket = bucket;
        this.kmsKey = kmsKey;
        this.s3 = s3;
    }

    private static S3Client createClient(String bucket, String region, String kmsKey, String jwtSecret) {
        if (bucket.isBlank() && region.isBlank() && kmsKey.isBlank()) {
            return null;
        }
        if (bucket.isBlank() || region.isBlank() || kmsKey.isBlank()) {
            throw new IllegalArgumentException("Configure all SKYNET_VIDEO environment variables");
        }
        if (jwtSecret.getBytes(StandardCharsets.UTF_8).length < 32 || jwtSecret.isBlank()) {
            throw new IllegalArgumentException("Configure JWT_SECRET with a random secret of at least 32 bytes");
        }
        return S3Client.builder().region(Region.of(region)).build();
    }

    public void upload(Long id, User user, MultipartFile video) throws IOException {
        String key = authorizedKey(id, user);
        try (var input = video.getInputStream()) {
            byte[] header = input.readNBytes(8);
            if (header.length < 8 || header[4] != 'f' || header[5] != 't'
                    || header[6] != 'y' || header[7] != 'p') {
                throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Expected an MP4 video");
            }
        }

        var request = PutObjectRequest.builder()
                .bucket(bucket).key(key).contentType(VIDEO_TYPE)
                .serverSideEncryption(ServerSideEncryption.AWS_KMS).ssekmsKeyId(kmsKey)
                .ifNoneMatch("*").build();
        var streams = ContentStreamProvider.fromInputStreamSupplier(() -> {
            try {
                return video.getInputStream();
            } catch (IOException exception) {
                throw new UncheckedIOException(exception);
            }
        });
        var body = RequestBody.fromContentProvider(streams, video.getSize(), VIDEO_TYPE);

        try {
            s3.putObject(request, body);
        } catch (S3Exception exception) {
            if (exception.statusCode() == 409 || exception.statusCode() == 412) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "A video is already attached or being uploaded");
            }
            throw storageUnavailable(exception);
        } catch (SdkException exception) {
            throw storageUnavailable(exception);
        }
    }

    public void download(Long id, User user, String range, HttpServletResponse response) throws IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "private, no-store");
        String key = authorizedKey(id, user);
        if (range != null && !BYTE_RANGE.matcher(range).matches()) {
            throw new ResponseStatusException(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
        }

        var request = GetObjectRequest.builder().bucket(bucket).key(key).range(range).build();
        try (var object = s3.getObject(request)) {
            var metadata = object.response();
            if (metadata.contentRange() != null) {
                response.setStatus(HttpStatus.PARTIAL_CONTENT.value());
                response.setHeader(HttpHeaders.CONTENT_RANGE, metadata.contentRange());
            }
            response.setContentType(VIDEO_TYPE);
            response.setContentLengthLong(metadata.contentLength());
            response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
            try {
                object.transferTo(response.getOutputStream());
            } catch (IOException exception) {
                object.abort();
                throw exception;
            }
        } catch (S3Exception exception) {
            if (exception.statusCode() == 404) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            if (exception.statusCode() == 416) {
                throw new ResponseStatusException(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE);
            }
            throw storageUnavailable(exception);
        } catch (SdkException exception) {
            throw storageUnavailable(exception);
        }
    }

    private String authorizedKey(Long id, User user) {
        if (user == null || !occurrences.existsByIdAndUser_Id(id, user.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (s3 == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Video storage is not configured");
        }
        return "occurrences/" + id + "/video.mp4";
    }

    private ResponseStatusException storageUnavailable(SdkException exception) {
        LOG.warn("Occurrence video storage request failed", exception);
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Video storage request failed");
    }

    @PreDestroy
    void close() {
        if (s3 != null) {
            s3.close();
        }
    }
}
