package com.prometis.appbuilder.platform.brand;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

/**
 * 브랜드 사이트 영상(static/brand/video)만 1년 캐시한다. 다른 정적 파일은 spring.web.resources 설정(캐시 안 함)을 따른다.
 * 주소의 ?v= 값(brand/layout.html 의 video 조각)으로 구분하므로 파일을 바꾸면 그 값을 올려야 한다.
 */
@Configuration
public class BrandStaticConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/brand/video/**")
                .addResourceLocations("classpath:/static/brand/video/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
    }
}
