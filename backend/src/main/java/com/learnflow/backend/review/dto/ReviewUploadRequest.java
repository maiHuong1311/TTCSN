package com.learnflow.backend.review.dto;

import jakarta.validation.constraints.*;
import org.springframework.web.multipart.MultipartFile;

public record ReviewUploadRequest(
    @Min(1) @Max(5) int rating,
    @NotBlank @Size(max = 5000) String comment,
    MultipartFile image
) {}
