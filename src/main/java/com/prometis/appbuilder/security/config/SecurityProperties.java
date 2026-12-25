package com.prometis.appbuilder.security.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * application.yml 의 platform.security 설정.
 *
 * tokenJwtSecretKey 는 로그인 토큰(JWT) 서명 키(base64, 디코딩해서 32바이트 이상)다.
 * 이 키를 아는 사람은 누구의 토큰이든 만들 수 있으므로 기본값을 두지 않는다. 없으면 서버가 뜨지 않는다 (SecurityBeanConfig).
 * 바꾸면 이미 발급된 토큰이 모두 무효가 되어 전원 다시 로그인해야 한다.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "platform.security")
public class SecurityProperties {
    private String tokenJwtSecretKey;
    private Long tokenAccessTokenExpireTime = 1000L * 60 * 15;
    private Long tokenRefreshTokenExpireTime = 1000L * 60 * 60 * 24 * 7;
    private String loginPath = "/login";
    private String consoleAccessPermissionCode = "SYS_ADMIN";
}
