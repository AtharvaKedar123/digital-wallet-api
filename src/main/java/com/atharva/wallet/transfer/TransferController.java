package com.atharva.wallet.transfer;

import com.atharva.wallet.security.AuthUser;
import com.atharva.wallet.transfer.TransferDtos.TransferRequest;
import com.atharva.wallet.transfer.TransferDtos.TransferResponse;
import com.atharva.wallet.transfer.TransferDtos.TransferResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transfers")
@Tag(name = "Transfers")
public class TransferController {

    static final String IDEMPOTENCY_HEADER = "Idempotency-Key";
    static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final TransferService transferService;

    public TransferController(TransferService transferService) {
        this.transferService = transferService;
    }

    @PostMapping
    @Operation(summary = "Send money to another wallet",
            description = "Returns 201 for a new transfer. Repeating a request with the same Idempotency-Key "
                    + "returns the original transfer with 200 and header Idempotent-Replayed: true.")
    public ResponseEntity<TransferResponse> create(
            @AuthenticationPrincipal AuthUser user,
            @Parameter(description = "Unique per payment, 8-64 chars, e.g. a UUID")
            @RequestHeader(IDEMPOTENCY_HEADER) String idempotencyKey,
            @Valid @RequestBody TransferRequest request) {
        TransferResult result = transferService.transfer(user.id(), idempotencyKey, request);
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header(REPLAYED_HEADER, String.valueOf(result.replayed()))
                .body(TransferResponse.from(result.transfer()));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one of my transfers")
    public TransferResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable Long id) {
        return TransferResponse.from(transferService.get(user.id(), id));
    }
}
