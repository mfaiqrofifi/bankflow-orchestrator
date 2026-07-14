package com.mfaiq.bankflow.gateway.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateTransferRequest(
        @NotBlank(message = "sourceAccount must not be blank")
        @Pattern(regexp = "[0-9]{1,20}", message = "sourceAccount must contain 1 to 20 digits")
        String sourceAccount,

        @NotBlank(message = "destinationAccount must not be blank")
        @Pattern(regexp = "[0-9]{1,20}", message = "destinationAccount must contain 1 to 20 digits")
        String destinationAccount,

        @NotNull(message = "amount is required")
        @Positive(message = "amount must be greater than zero")
        Long amount,

        @NotBlank(message = "currency must not be blank")
        @Pattern(regexp = "(?i)IDR", message = "currency must be IDR")
        String currency,

        @Size(max = 255, message = "description must not exceed 255 characters")
        String description) {

    @JsonIgnore
    @AssertTrue(message = "sourceAccount and destinationAccount must differ")
    public boolean isAccountsDifferent() {
        return sourceAccount == null || destinationAccount == null || !sourceAccount.equals(destinationAccount);
    }
}
