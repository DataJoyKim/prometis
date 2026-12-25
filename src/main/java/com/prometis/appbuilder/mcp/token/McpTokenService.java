package com.prometis.appbuilder.mcp.token;

import com.prometis.appbuilder.app.security.appuser.AppUser;
import com.prometis.appbuilder.app.security.appuser.AppUserRepository;
import com.prometis.appbuilder.mcp.McpProperties;
import com.prometis.appbuilder.platform.application.Application;
import com.prometis.appbuilder.platform.application.ApplicationRepository;
import com.prometis.appbuilder.platform.application.ApplicationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.*;

/**
 * MCP 토큰 발급/조회/폐기와 요청 인증.
 *
 * 발급: MCP 를 켠 애플리케이션에서, 그 애플리케이션의 관리자(AppUser APPLICATION_ADMIN)만 할 수 있다.
 * 인증: 토큰이 있고, 만료되지 않았고, 애플리케이션이 ACTIVE 이고 MCP 가 켜져 있고,
 *       발급자가 아직 그 애플리케이션의 관리자일 때만 통과한다 (관리자에서 빠지면 그가 만든 토큰은 그 즉시 못 쓴다).
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(McpProperties.class)
public class McpTokenService {
    public static final String TOKEN_PREFIX = "pmcp_";
    private static final int NAME_MAX_LENGTH = 100;
    // 마지막 사용 시각은 이 간격보다 자주 쓰지 않는다
    private static final int USE_RECORD_INTERVAL_MINUTES = 5;

    private final McpTokenRepository tokenRepository;
    private final McpSettingService settingService;
    private final AppUserRepository appUserRepository;
    private final ApplicationRepository applicationRepository;
    private final McpProperties properties;
    private final SecureRandom random = new SecureRandom();

    public record IssuedToken(String token, McpToken saved) {
    }

    @Transactional
    public IssuedToken issue(String applicationId, Long userId, String name, Collection<String> scopeCodes, Integer days) {
        requireEnabled(applicationId);
        requireAppAdmin(applicationId, userId);

        String trimmedName = name == null ? "" : name.trim();
        if(trimmedName.isEmpty()) {
            throw McpException.badRequest("토큰 이름을 입력해주세요.");
        }
        if(trimmedName.length() > NAME_MAX_LENGTH) {
            throw McpException.badRequest("토큰 이름은 " + NAME_MAX_LENGTH + "자까지 쓸 수 있습니다.");
        }

        Set<McpScope> scopes = EnumSet.noneOf(McpScope.class);
        for(String code : scopeCodes == null ? List.<String>of() : scopeCodes) {
            scopes.add(McpScope.of(code).orElseThrow(() -> McpException.badRequest("알 수 없는 범위입니다: " + code)));
        }
        if(scopes.isEmpty()) {
            throw McpException.badRequest("범위를 하나 이상 고르세요.");
        }

        int validDays = days == null ? properties.tokenDefaultDays() : days;
        if(validDays < 1 || validDays > properties.tokenMaxDays()) {
            throw McpException.badRequest("유효 기간은 1일부터 " + properties.tokenMaxDays() + "일까지 정할 수 있습니다.");
        }

        String raw = newToken();
        LocalDateTime now = LocalDateTime.now();
        McpToken saved = tokenRepository.save(McpToken.builder()
                .applicationId(applicationId)
                .name(trimmedName)
                .tokenHash(hash(raw))
                .tokenPrefix(raw.substring(0, TOKEN_PREFIX.length() + 4))
                .scopes(McpScope.join(scopes))
                .issuerUserId(userId)
                .createdAt(now)
                .expiresAt(now.plusDays(validDays))
                .build());
        return new IssuedToken(raw, saved);
    }

    @Transactional(readOnly = true)
    public List<McpToken> list(String applicationId) {
        return tokenRepository.findByApplicationIdOrderByCreatedAtDesc(applicationId);
    }

    @Transactional
    public void revoke(String applicationId, Long id) {
        McpToken token = tokenRepository.findByIdAndApplicationId(id, applicationId)
                .orElseThrow(() -> McpException.notFound("토큰이 없습니다."));
        tokenRepository.delete(token);
    }

    /**
     * Authorization: Bearer {token} 의 토큰을 확인한다. 통과하지 못하면 McpException(401/403).
     */
    @Transactional
    public McpPrincipal authenticate(String rawToken) {
        if(rawToken == null || rawToken.isBlank() || !rawToken.startsWith(TOKEN_PREFIX)) {
            throw McpException.unauthorized("MCP 토큰이 필요합니다. 애플리케이션 콘솔 MCP 화면에서 발급한 토큰을 Authorization: Bearer 로 보내세요.");
        }

        McpToken token = tokenRepository.findByTokenHash(hash(rawToken.trim()))
                .orElseThrow(() -> McpException.unauthorized("유효하지 않은 토큰입니다."));

        LocalDateTime now = LocalDateTime.now();
        if(token.isExpired(now)) {
            throw McpException.unauthorized("만료된 토큰입니다. 콘솔에서 새로 발급하세요.");
        }

        String applicationId = token.getApplicationId();
        Application application = applicationRepository.findByApplicationId(applicationId)
                .orElseThrow(() -> McpException.unauthorized("유효하지 않은 토큰입니다."));
        if(!ApplicationStatus.ACTIVE.name().equals(application.getStatus())) {
            throw McpException.forbidden("사용 중이 아닌 애플리케이션입니다.");
        }
        if(!settingService.get(applicationId).isEnabled()) {
            throw McpException.forbidden("이 애플리케이션은 MCP 를 사용하지 않습니다. 애플리케이션 관리자가 콘솔 MCP 화면에서 켤 수 있습니다.");
        }
        if(appUserRepository.findByUserIdAndApplicationIdAndAuthority(token.getIssuerUserId(), applicationId, AppUser.AUTHORITY_APPLICATION_ADMIN).isEmpty()) {
            throw McpException.unauthorized("토큰을 발급한 사용자가 더 이상 이 애플리케이션의 관리자가 아닙니다.");
        }

        tokenRepository.recordUse(token.getId(), now, now.minusMinutes(USE_RECORD_INTERVAL_MINUTES));
        return new McpPrincipal(token.getId(), applicationId, token.getIssuerUserId(), token.scopeSet());
    }

    public void requireEnabled(String applicationId) {
        if(!settingService.get(applicationId).isEnabled()) {
            throw McpException.forbidden("MCP 를 먼저 켜 주세요. 이 화면 위쪽의 MCP 사용 스위치입니다.");
        }
    }

    public void requireAppAdmin(String applicationId, Long userId) {
        if(userId == null || appUserRepository.findByUserIdAndApplicationIdAndAuthority(userId, applicationId, AppUser.AUTHORITY_APPLICATION_ADMIN).isEmpty()) {
            throw McpException.forbidden("이 애플리케이션의 관리자만 할 수 있습니다.");
        }
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return TOKEN_PREFIX + HexFormat.of().formatHex(bytes);
    }

    static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
