package com.resolveai.identity.auth;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.resolveai.identity.service.CredentialService;
import com.resolveai.identity.service.UserInfo;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
class AuthController {
    private final CredentialService credentials;
    private final AccessTokens tokens;

    AuthController(CredentialService credentials, AccessTokens tokens) {
        this.credentials = credentials;
        this.tokens = tokens;
    }

    record LoginRequest(String username, @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String password) {
        @Override public String toString() { return "LoginRequest[redacted]"; }
    }

    record LoginResponse(String accessToken, String tokenType, long expiresIn, UserInfo user) {
        @Override public String toString() { return "LoginResponse[redacted]"; }
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    LoginResponse login(@RequestBody LoginRequest request) {
        var user = credentials.authenticate(request.username(), request.password());
        return new LoginResponse(tokens.issue(user.userId()), "Bearer", tokens.ttl().toSeconds(), user);
    }

    @GetMapping("/me")
    UserInfo me(@AuthenticationPrincipal UserInfo user) {
        return user;
    }

    @ExceptionHandler({BadCredentialsException.class, HttpMessageNotReadableException.class})
    @ResponseStatus(HttpStatus.UNAUTHORIZED)
    Map<String, String> invalidLogin() {
        return Map.of("error", "INVALID_CREDENTIALS");
    }
}
