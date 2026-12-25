package com.prometis.appbuilder.security.config;

import com.prometis.appbuilder.security.token.JwtProvider;
import com.prometis.core.crypto.BCryptPasswordEncoder;
import com.prometis.core.crypto.PasswordEncoder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SecurityBeanConfig {
    @Autowired
    private SecurityProperties config;

    @Bean
    public JwtProvider jwtProvider() {
        String secretKey = config.getTokenJwtSecretKey();
        if(secretKey == null || secretKey.isBlank()) {
            throw new IllegalStateException("platform.security.token-jwt-secret-key 가 없습니다. "
                    + "JWT_SECRET_KEY 환경변수에 base64 키(디코딩해서 32바이트 이상, 예: openssl rand -base64 48)를 설정해주세요.");
        }

        return new JwtProvider(config.getTokenJwtSecretKey(), config.getTokenAccessTokenExpireTime(), config.getTokenRefreshTokenExpireTime());
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
