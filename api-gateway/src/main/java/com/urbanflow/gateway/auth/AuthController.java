package com.urbanflow.gateway.auth;

import com.urbanflow.gateway.error.InvalidCredentialsException;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final String INVALID_CREDENTIALS_MESSAGE = "Identifiants invalides";

    private final UserDirectory userDirectory;
    private final JwtService jwtService;

    public AuthController(UserDirectory userDirectory, JwtService jwtService) {
        this.userDirectory = userDirectory;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public Mono<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return Mono.fromCallable(() -> userDirectory.authenticate(request.username(), request.password())
                        .map(account -> {
                            JwtService.IssuedToken issued = jwtService.issueToken(account.username(), account.role());
                            return new LoginResponse(issued.token(), "Bearer", issued.expiresInSeconds(), account.role());
                        })
                        .orElseThrow(() -> new InvalidCredentialsException(INVALID_CREDENTIALS_MESSAGE)))
                .subscribeOn(Schedulers.boundedElastic());
    }

    @GetMapping("/me")
    public Mono<MeResponse> me(@AuthenticationPrincipal Jwt jwt) {
        return Mono.just(new MeResponse(jwt.getSubject(), jwt.getClaimAsString("role")));
    }
}
