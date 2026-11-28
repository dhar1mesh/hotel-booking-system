package com.rupeek.hotelbooking.api.dto;

import com.rupeek.hotelbooking.domain.model.OwnerAccount;
import com.rupeek.hotelbooking.domain.model.OwnerType;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.Set;

public final class OwnerDtos {

    private OwnerDtos() {
    }

    public record RegisterOwnerRequest(
            @NotBlank(message = "Owner name is required")
            String name,
            @NotBlank(message = "Owner email is required")
            @Email(message = "Owner email must be valid")
            String email,
            @NotNull(message = "Owner type is required (INDIVIDUAL or GROUP)")
            OwnerType type
    ) {
    }

    public record OwnerResponse(
            String id,
            String name,
            String email,
            OwnerType type,
            Set<String> propertyIds,
            Instant createdAt
    ) {
        public static OwnerResponse from(OwnerAccount owner) {
            return new OwnerResponse(
                    owner.getId(),
                    owner.getName(),
                    owner.getEmail(),
                    owner.getType(),
                    owner.getPropertyIds(),
                    owner.getCreatedAt()
            );
        }
    }
}
