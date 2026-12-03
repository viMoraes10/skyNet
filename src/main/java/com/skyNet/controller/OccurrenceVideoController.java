package com.skyNet.controller;

import com.skyNet.model.User;
import com.skyNet.service.OccurrenceVideoService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/occurrence/{id}/video")
@SecurityRequirement(name = "bearerAuth")
public class OccurrenceVideoController {
    private final OccurrenceVideoService videos;

    public OccurrenceVideoController(OccurrenceVideoService videos) {
        this.videos = videos;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public void upload(@PathVariable Long id, @AuthenticationPrincipal User user,
                       @RequestPart("video") MultipartFile video) throws IOException {
        videos.upload(id, user, video);
    }

    @GetMapping
    public void download(@PathVariable Long id, @AuthenticationPrincipal User user,
                         @RequestHeader(name = HttpHeaders.RANGE, required = false) String range,
                         HttpServletResponse response) throws IOException {
        videos.download(id, user, range, response);
    }
}
