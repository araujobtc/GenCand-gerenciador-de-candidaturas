package com.gencand.gencand_api.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record NovoEmailRequest(
        @NotBlank @Email @Size(max = 254) String email
) {
}
