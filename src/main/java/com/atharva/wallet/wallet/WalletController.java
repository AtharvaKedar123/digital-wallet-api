package com.atharva.wallet.wallet;

import com.atharva.wallet.common.PageResponse;
import com.atharva.wallet.security.AuthUser;
import com.atharva.wallet.wallet.WalletDtos.LedgerEntryResponse;
import com.atharva.wallet.wallet.WalletDtos.TopUpRequest;
import com.atharva.wallet.wallet.WalletDtos.WalletResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/wallets")
@Tag(name = "Wallets")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a wallet for the logged-in user")
    public WalletResponse create(@AuthenticationPrincipal AuthUser user) {
        return walletService.create(user.id());
    }

    @GetMapping("/me")
    @Operation(summary = "Get my wallet and balance")
    public WalletResponse mine(@AuthenticationPrincipal AuthUser user) {
        return walletService.getMine(user.id());
    }

    @PostMapping("/me/top-up")
    @Operation(summary = "Add money to my wallet")
    public WalletResponse topUp(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TopUpRequest request) {
        return walletService.topUp(user.id(), request.amount());
    }

    @GetMapping("/me/transactions")
    @Operation(summary = "My ledger entries, newest first")
    public PageResponse<LedgerEntryResponse> history(@AuthenticationPrincipal AuthUser user,
                                                     @RequestParam(defaultValue = "0") @Min(0) int page,
                                                     @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return walletService.history(user.id(), page, size);
    }
}
