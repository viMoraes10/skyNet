package com.skyNet.service;

import com.skyNet.dto.OccurrenceDTO;
import com.skyNet.model.Occurrence;
import com.skyNet.model.User;
import com.skyNet.repository.OccurrenceRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.ResponseInputStream;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class OccurrenceVideoServiceTest {
    private static final long OCCURRENCE_ID = 12L;
    private static final long USER_ID = 42L;

    private final OccurrenceRepository occurrences = mock(OccurrenceRepository.class);
    private final S3Client s3 = mock(S3Client.class);
    private final User user = mock(User.class);
    private final OccurrenceVideoService videos = new OccurrenceVideoService(occurrences, "videos", "key", s3);

    @Test
    void refusesUploadAndDownloadForAnotherUserBeforeContactingS3() {
        when(user.getId()).thenReturn(USER_ID);

        var upload = assertThrows(ResponseStatusException.class,
                () -> videos.upload(OCCURRENCE_ID, user, mp4()));
        var download = assertThrows(ResponseStatusException.class,
                () -> videos.download(OCCURRENCE_ID, user, null, new MockHttpServletResponse()));

        assertEquals(HttpStatus.NOT_FOUND, upload.getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, download.getStatusCode());
        verifyNoInteractions(s3);
    }

    @Test
    void storesVideoWithKmsEncryptionAndPreventsOverwrite() throws Exception {
        allowOwner();
        videos.upload(OCCURRENCE_ID, user, mp4());

        var captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3).putObject(captor.capture(), any(RequestBody.class));
        var request = captor.getValue();
        assertEquals("occurrences/12/video.mp4", request.key());
        assertEquals(ServerSideEncryption.AWS_KMS, request.serverSideEncryption());
        assertEquals("key", request.ssekmsKeyId());
        assertEquals("*", request.ifNoneMatch());
    }

    @Test
    void streamsRequestedBytesOnlyForOwner() throws Exception {
        allowOwner();
        byte[] bytes = {3, 4};
        var metadata = GetObjectResponse.builder().contentLength(2L).contentRange("bytes 2-3/8").build();
        when(s3.getObject(any(GetObjectRequest.class)))
                .thenReturn(new ResponseInputStream<>(metadata, new ByteArrayInputStream(bytes)));
        var response = new MockHttpServletResponse();

        videos.download(OCCURRENCE_ID, user, "bytes=2-3", response);

        var captor = ArgumentCaptor.forClass(GetObjectRequest.class);
        verify(s3).getObject(captor.capture());
        assertEquals("bytes=2-3", captor.getValue().range());
        assertEquals(206, response.getStatus());
        assertEquals("bytes 2-3/8", response.getHeader("Content-Range"));
        assertEquals("private, no-store", response.getHeader("Cache-Control"));
        assertArrayEquals(bytes, response.getContentAsByteArray());
    }

    @Test
    void returnsNotFoundWhenAnOwnedOccurrenceHasNoVideo() {
        allowOwner();
        when(s3.getObject(any(GetObjectRequest.class)))
                .thenThrow(S3Exception.builder().statusCode(404).build());

        var error = assertThrows(ResponseStatusException.class,
                () -> videos.download(OCCURRENCE_ID, user, null, new MockHttpServletResponse()));

        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
    }

    @Test
    void ignoresClientSuppliedOwnerWhenCreatingOrEditingAnOccurrence() {
        when(user.getId()).thenReturn(USER_ID);
        var dto = new OccurrenceDTO(null, "Teste", 1.0, LocalDate.of(2026, 1, 1), 99L);
        when(occurrences.save(any(Occurrence.class))).thenAnswer(call -> call.getArgument(0));
        var service = new OccurrenceService(occurrences);
        var existing = new Occurrence();
        existing.setUser(user);
        when(occurrences.findByIdAndUser_Id(OCCURRENCE_ID, USER_ID)).thenReturn(Optional.of(existing));

        assertEquals(USER_ID, service.create(dto, user).userId());
        assertEquals(USER_ID, service.update(OCCURRENCE_ID, dto, user).userId());
    }

    private void allowOwner() {
        when(user.getId()).thenReturn(USER_ID);
        when(occurrences.existsByIdAndUser_Id(OCCURRENCE_ID, USER_ID)).thenReturn(true);
    }

    private MockMultipartFile mp4() {
        return new MockMultipartFile("video", "clip.mp4", "video/mp4",
                new byte[]{0, 0, 0, 8, 'f', 't', 'y', 'p'});
    }
}
