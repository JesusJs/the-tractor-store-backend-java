package com.tractorstore.cart.infrastructure.web.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.tractorstore.shared.infrastructure.web.InputPatterns;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Body of {@code POST /cart/items}. Other fields (quantity, price...) are never bound. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AddCartItemRequest(
    @Schema(description = "Variant SKU; one unit is added", example = "CL-01-GR")
        @NotBlank @Size(max = 20) @Pattern(regexp = InputPatterns.CATALOG_ID, message = InputPatterns.CATALOG_ID_MESSAGE) String sku) {}
