package org.example.minis3deployer.web;

import jakarta.validation.Valid;
import org.example.minis3deployer.auth.ApiTokenService;
import org.example.minis3deployer.auth.CurrentUser;
import org.example.minis3deployer.domain.ApiToken;
import org.example.minis3deployer.web.dto.Dtos.CreateTokenRequest;
import org.example.minis3deployer.web.dto.Dtos.CreatedTokenResponse;
import org.example.minis3deployer.web.dto.Dtos.TokenResponse;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Manage your own API tokens. Needs a logged-in session: see SecurityConfig. */
@RestController
@RequestMapping("/api/tokens")
public class ApiTokenController {

    private final ApiTokenService tokens;

    public ApiTokenController(ApiTokenService tokens) {
        this.tokens = tokens;
    }

    @GetMapping
    public List<TokenResponse> list() {
        return tokens.list(CurrentUser.id()).stream().map(ApiTokenController::toResponse).toList();
    }

    /** The response is the only time the secret is ever shown. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreatedTokenResponse create(@Valid @RequestBody CreateTokenRequest request) {
        ApiTokenService.Created created = tokens.create(CurrentUser.id(), request.name(), request.expiresInDays());
        return new CreatedTokenResponse(toResponse(created.token()), created.secret());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID id) {
        tokens.revoke(CurrentUser.id(), id);
    }

    private static TokenResponse toResponse(ApiToken t) {
        return new TokenResponse(t.getId(), t.getName(), t.getHint(),
                t.getCreatedAt(), t.getExpiresAt(), t.getLastUsedAt());
    }
}
