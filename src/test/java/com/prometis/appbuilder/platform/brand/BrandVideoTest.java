package com.prometis.appbuilder.platform.brand;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 브랜드 사이트 영상은 로그인 없이 부분 요청(Range)으로 받을 수 있고 오래 캐시된다 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:brand-video;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.quartz.auto-startup=false"
})
@AutoConfigureMockMvc
class BrandVideoTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void 영상은_로그인_없이_부분_요청에_206으로_응답하고_장기_캐시된다() throws Exception {
        mockMvc.perform(get("/brand/video/prometis-hero.mp4?v=1").header("Range", "bytes=0-1"))
                .andExpect(status().isPartialContent())
                .andExpect(content().contentType("video/mp4"))
                .andExpect(header().string("Content-Length", "2"))
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"));
    }

    @Test
    void 포스터도_로그인_없이_받고_없는_파일은_404() throws Exception {
        mockMvc.perform(get("/brand/video/prometis-hero-poster.jpg"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"));
        mockMvc.perform(get("/brand/video/none.mp4")).andExpect(status().isNotFound());
    }

    @Test
    void 다른_정적_파일의_캐시_설정은_그대로다() throws Exception {
        mockMvc.perform(get("/brand/assets/brand.css"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"));
    }
}
