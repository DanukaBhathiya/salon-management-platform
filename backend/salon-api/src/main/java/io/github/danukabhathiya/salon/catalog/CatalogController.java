package io.github.danukabhathiya.salon.catalog;

import io.github.danukabhathiya.salon.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/salon/services")
class CatalogController {

    record ServiceRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 1000) String description,
            @NotNull @Min(5) @Max(1440) Integer durationMinutes,
            @NotNull @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal price,
            @NotNull Boolean active) {}

    record ServiceResponse(UUID id, String name, String description, int durationMinutes, BigDecimal price,
            String currency, boolean active) {

        static ServiceResponse of(SalonService s) {
            return new ServiceResponse(s.getId(), s.getName(), s.getDescription(), s.getDurationMinutes(), s.getPrice(),
                    s.getCurrency(), s.isActive());
        }
    }

    private final CatalogService catalog;

    CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    PageResponse<ServiceResponse> list(@RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return catalog.list(page, size);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ServiceResponse create(@Valid @RequestBody ServiceRequest request) {
        return catalog.create(request);
    }

    @PutMapping("/{id}")
    ServiceResponse update(@PathVariable UUID id, @Valid @RequestBody ServiceRequest request) {
        return catalog.update(id, request);
    }

    /** Deactivates the service. Its record is kept for past appointments. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deactivate(@PathVariable UUID id) {
        catalog.deactivate(id);
    }
}
