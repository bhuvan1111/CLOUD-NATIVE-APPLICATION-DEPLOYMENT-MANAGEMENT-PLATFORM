package com.cloudops.platform.auth.service;

import com.cloudops.platform.audit.service.AuditService;
import com.cloudops.platform.auth.dto.AuthDtos.*;
import com.cloudops.platform.auth.entity.RefreshToken;
import com.cloudops.platform.auth.entity.Role;
import com.cloudops.platform.auth.entity.User;
import com.cloudops.platform.auth.repository.RefreshTokenRepository;
import com.cloudops.platform.auth.repository.RoleRepository;
import com.cloudops.platform.auth.repository.UserRepository;
import com.cloudops.platform.auth.security.JwtService;
import com.cloudops.platform.auth.security.UserPrincipal;
import com.cloudops.platform.common.exception.CloudOpsException;
import com.cloudops.platform.common.exception.ConflictException;
import com.cloudops.platform.common.exception.ResourceNotFoundException;
import com.cloudops.platform.config.CloudOpsProperties;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final CloudOpsProperties properties;
    private final AuditService auditService;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(UserRepository userRepository,
                       RoleRepository roleRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager,
                       JwtService jwtService,
                       CloudOpsProperties properties,
                       AuditService auditService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.properties = properties;
        this.auditService = auditService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest req, String ipAddress) {
        if (userRepository.existsByEmailIgnoreCase(req.email())) {
            throw new ConflictException("An account with this email already exists.");
        }
        if (userRepository.existsByUsernameIgnoreCase(req.username())) {
            throw new ConflictException("This username is already taken.");
        }

        Role developerRole = roleRepository.findByName("ROLE_DEVELOPER")
                .orElseThrow(() -> new CloudOpsException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "ROLE_MISSING", "Default role ROLE_DEVELOPER is not seeded."));

        User user = new User();
        user.setEmail(req.email().trim().toLowerCase(Locale.ROOT));
        user.setUsername(req.username().trim());
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setFullName(req.fullName().trim());
        user.setActive(true);
        user.setRoles(new HashSet<>(Set.of(developerRole)));

        User saved = userRepository.save(user);
        auditService.record(saved.getId(), saved.getUsername(), "USER_REGISTER", "USER",
                saved.getId().toString(), "SUCCESS", ipAddress, Map.of("role", "ROLE_DEVELOPER"));

        return issueTokens(saved);
    }

    @Transactional
    public AuthResponse login(LoginRequest req, String ipAddress) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(req.identifier().trim(), req.password())
            );
        } catch (BadCredentialsException ex) {
            auditService.record(null, req.identifier(), "USER_LOGIN", "USER",
                    null, "FAILURE", ipAddress, Map.of("reason", "bad_credentials"));
            throw ex;
        }

        User user = userRepository.findByEmailIgnoreCase(req.identifier().trim())
                .or(() -> userRepository.findByUsernameIgnoreCase(req.identifier().trim()))
                .orElseThrow(() -> new BadCredentialsException("Invalid credentials"));

        if (!user.isActive()) {
            throw new CloudOpsException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "This user account has been deactivated.");
        }

        user.setLastLoginAt(Instant.now());
        userRepository.save(user);

        auditService.record(user.getId(), user.getUsername(), "USER_LOGIN", "USER",
                user.getId().toString(), "SUCCESS", ipAddress, Map.of());

        return issueTokens(user);
    }

    @Transactional
    public AuthResponse refresh(RefreshRequest req) {
        String tokenHash = sha256Hex(req.refreshToken());
        RefreshToken stored = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new CloudOpsException(HttpStatus.UNAUTHORIZED,
                        "INVALID_REFRESH_TOKEN", "Refresh token is invalid."));

        if (stored.isRevoked() || stored.getExpiresAt().isBefore(Instant.now())) {
            throw new CloudOpsException(HttpStatus.UNAUTHORIZED,
                    "EXPIRED_REFRESH_TOKEN", "Refresh token is expired or revoked. Please log in again.");
        }

        stored.setRevoked(true);
        refreshTokenRepository.save(stored);

        User user = stored.getUser();
        if (!user.isActive()) {
            throw new CloudOpsException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED", "Account is deactivated.");
        }

        return issueTokens(user);
    }

    @Transactional
    public void logout(UUID userId, String username, String refreshToken, String ipAddress) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            refreshTokenRepository.findByTokenHash(sha256Hex(refreshToken))
                    .ifPresent(rt -> {
                        rt.setRevoked(true);
                        refreshTokenRepository.save(rt);
                    });
        } else {
            refreshTokenRepository.revokeAllActiveByUserId(userId);
        }
        auditService.record(userId, username, "USER_LOGOUT", "USER",
                userId.toString(), "SUCCESS", ipAddress, Map.of());
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getProfile(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        return toProfile(user);
    }

    @Transactional
    public UserProfileResponse updateProfile(UUID userId, UpdateProfileRequest req) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));
        user.setFullName(req.fullName().trim());
        return toProfile(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public List<UserProfileResponse> listAllUsers() {
        return userRepository.findAll().stream()
                .sorted(Comparator.comparing(User::getCreatedAt).reversed())
                .map(AuthService::toProfile)
                .toList();
    }

    @Transactional
    public UserProfileResponse updateUserRoles(UUID actorId, String actorUsername, UUID targetUserId,
                                               Set<String> roleNames, String ipAddress) {
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", targetUserId));
        if (roleNames == null || roleNames.isEmpty()) {
            throw new CloudOpsException(HttpStatus.BAD_REQUEST, "ROLES_REQUIRED", "At least one role must be assigned.");
        }
        Set<Role> resolved = new HashSet<>();
        for (String rn : roleNames) {
            Role r = roleRepository.findByName(rn)
                    .orElseThrow(() -> new CloudOpsException(HttpStatus.BAD_REQUEST, "INVALID_ROLE", "Unknown role: " + rn));
            resolved.add(r);
        }
        target.setRoles(resolved);
        User saved = userRepository.save(target);
        auditService.record(actorId, actorUsername, "ADMIN_UPDATE_ROLES", "USER",
                targetUserId.toString(), "SUCCESS", ipAddress, Map.of("roles", roleNames));
        return toProfile(saved);
    }

    @Transactional
    public UserProfileResponse updateUserStatus(UUID actorId, String actorUsername, UUID targetUserId,
                                                boolean active, String ipAddress) {
        User target = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", targetUserId));
        target.setActive(active);
        if (!active) {
            refreshTokenRepository.revokeAllActiveByUserId(targetUserId);
        }
        User saved = userRepository.save(target);
        auditService.record(actorId, actorUsername, "ADMIN_UPDATE_USER_STATUS", "USER",
                targetUserId.toString(), "SUCCESS", ipAddress, Map.of("active", active));
        return toProfile(saved);
    }

    private AuthResponse issueTokens(User user) {
        UserPrincipal principal = new UserPrincipal(user);
        String accessToken = jwtService.generateAccessToken(principal);

        byte[] rawBytes = new byte[48];
        secureRandom.nextBytes(rawBytes);
        String rawRefreshToken = Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes);

        RefreshToken entity = new RefreshToken();
        entity.setUser(user);
        entity.setTokenHash(sha256Hex(rawRefreshToken));
        entity.setExpiresAt(Instant.now().plusMillis(properties.security().refreshTokenExpirationMs()));
        entity.setRevoked(false);
        refreshTokenRepository.save(entity);

        return new AuthResponse(
                accessToken,
                rawRefreshToken,
                "Bearer",
                properties.security().accessTokenExpirationMs() / 1000L,
                toProfile(user)
        );
    }

    public static UserProfileResponse toProfile(User user) {
        Set<String> roleNames = user.getRoles().stream()
                .map(Role::getName)
                .collect(Collectors.toCollection(TreeSet::new));
        return new UserProfileResponse(
                user.getId(),
                user.getEmail(),
                user.getUsername(),
                user.getFullName(),
                user.isActive(),
                roleNames,
                user.getLastLoginAt(),
                user.getCreatedAt()
        );
    }

    private String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }
}
