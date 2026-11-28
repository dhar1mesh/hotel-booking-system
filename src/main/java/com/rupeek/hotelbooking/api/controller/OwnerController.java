package com.rupeek.hotelbooking.api.controller;

import com.rupeek.hotelbooking.api.dto.OwnerDtos.OwnerResponse;
import com.rupeek.hotelbooking.api.dto.OwnerDtos.RegisterOwnerRequest;
import com.rupeek.hotelbooking.api.dto.PropertyDtos.PropertyResponse;
import com.rupeek.hotelbooking.application.OwnerAndPropertyService;
import com.rupeek.hotelbooking.application.OwnerAndPropertyService.RegisterOwnerCommand;
import com.rupeek.hotelbooking.domain.model.OwnerAccount;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/owners")
@Tag(name = "Owners", description = "Manage single-property and multi-property owner accounts")
public class OwnerController {

    private final OwnerAndPropertyService ownerAndPropertyService;

    public OwnerController(OwnerAndPropertyService ownerAndPropertyService) {
        this.ownerAndPropertyService = ownerAndPropertyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register an owner account (INDIVIDUAL or GROUP)")
    public OwnerResponse registerOwner(@Valid @RequestBody RegisterOwnerRequest request) {
        OwnerAccount owner = ownerAndPropertyService.registerOwner(
                new RegisterOwnerCommand(request.name(), request.email(), request.type())
        );
        return OwnerResponse.from(owner);
    }

    @GetMapping("/{ownerId}")
    @Operation(summary = "Get owner details")
    public OwnerResponse getOwner(@PathVariable String ownerId) {
        return OwnerResponse.from(ownerAndPropertyService.getOwner(ownerId));
    }

    @GetMapping("/{ownerId}/properties")
    @Operation(summary = "List all properties managed by an owner")
    public List<PropertyResponse> getOwnerProperties(@PathVariable String ownerId) {
        return ownerAndPropertyService.getPropertiesForOwner(ownerId).stream()
                .map(PropertyResponse::from)
                .toList();
    }
}
