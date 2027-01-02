package com.prometis.appbuilder.platform.brand;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 브랜드 사이트의 모든 화면이 실제 Thymeleaf 템플릿(공통 조각 포함)으로 끝까지 렌더링되는지 확인한다.
 * 환경변수 BRAND_RENDER_DIR 을 주면 렌더링 결과를 그 폴더에 남긴다 (화면 확인용).
 */
class BrandViewControllerTest {

    private static final String[][] PAGES = {
            {"/brand", "index"},
            {"/brand/", "index"},
            {"/brand/solution", "solution"},
            {"/brand/platform", "platform"},
            {"/brand/features", "features"},
            {"/brand/use-cases", "use-cases"},
            {"/brand/about", "about"},
            {"/brand/start", "start"},
            {"/brand/docs", "docs-index"},
    };

    /** 문서 페이지: 컨트롤러 목록의 모든 slug 를 렌더링해 본다 (목록과 템플릿이 어긋나면 실패) */
    private static final String[] DOC_SLUGS = BrandViewController.DOC_PAGES.toArray(String[]::new);

    private MockMvc mockMvc() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);
        ThymeleafViewResolver viewResolver = new ThymeleafViewResolver();
        viewResolver.setTemplateEngine(engine);
        viewResolver.setCharacterEncoding("UTF-8");
        return MockMvcBuilders.standaloneSetup(new BrandViewController()).setViewResolvers(viewResolver).build();
    }

    @Test
    void 브랜드_사이트_화면이_모두_렌더링된다() throws Exception {
        MockMvc mvc = mockMvc();
        String dir = System.getenv("BRAND_RENDER_DIR");
        for (String[] page : PAGES) {
            String html = mvc.perform(get(page[0])).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            // 공통 조각(헤더 / 푸터)이 들어가고 Thymeleaf 속성이 남지 않아야 한다
            assertTrue(html.contains("class=\"site-header\""), page[0]);
            assertTrue(html.contains("class=\"site-footer\""), page[0]);
            assertTrue(html.contains("mailto:prometisapp@gmail.com"), page[0]);
            assertTrue(!java.util.regex.Pattern.compile("\\sth:[a-z]").matcher(html).find(), page[0]);
            if (dir != null) {
                Files.writeString(Path.of(dir, page[1] + ".html"), html, StandardCharsets.UTF_8);
            }
        }
    }

    @Test
    void 문서_페이지가_모두_렌더링되고_목차에서_현재_문서가_표시된다() throws Exception {
        MockMvc mvc = mockMvc();
        String dir = System.getenv("BRAND_RENDER_DIR");
        for (String slug : DOC_SLUGS) {
            String html = mvc.perform(get("/brand/docs/" + slug)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertTrue(html.contains("class=\"docs-side\""), slug);
            assertTrue(html.contains("class=\"doc-pager\""), slug);
            assertTrue(!java.util.regex.Pattern.compile("\\sth:[a-z]").matcher(html).find(), slug);
            assertTrue(java.util.regex.Pattern.compile("<a href=\"/brand/docs/" + slug + "\"[^>]*class=\"is-active\"").matcher(html).find(), slug);
            if (dir != null) {
                Files.writeString(Path.of(dir, "docs-" + slug + ".html"), html, StandardCharsets.UTF_8);
            }
        }
    }

    @Test
    void 없는_문서는_404() throws Exception {
        mockMvc().perform(get("/brand/docs/unknown")).andExpect(status().isNotFound());
        mockMvc().perform(get("/brand/docs/layout")).andExpect(status().isNotFound());
        mockMvc().perform(get("/brand/docs/install")).andExpect(status().isNotFound());
        mockMvc().perform(get("/brand/docs/configuration")).andExpect(status().isNotFound());
    }

    @Test
    void 현재_메뉴가_표시된다() throws Exception {
        String html = mockMvc().perform(get("/brand/features"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(java.util.regex.Pattern.compile("<a href=\"/brand/features\"[^>]*class=\"is-active\"").matcher(html).find());
        assertTrue(java.util.regex.Pattern.compile("<a href=\"/brand/features\"[^>]*aria-current=\"page\"").matcher(html).find());
        // 다른 메뉴에는 aria-current 가 붙지 않는다
        assertTrue(java.util.regex.Pattern.compile("<a href=\"/brand/solution\">").matcher(html).find());
    }

    @Test
    void 히어로와_기능_섹션마다_맞는_영상이_나오고_파일이_있다() throws Exception {
        // 메인은 히어로 다음에 할 수 있는 일 영상이 온다
        assertEquals(List.of("prometis-hero", "prometis-case-01-ai-page", "prometis-case-02-crud", "prometis-case-03-dashboard",
                "prometis-case-04-workflow", "prometis-case-05-scheduler", "prometis-case-06-rest-api",
                "prometis-case-07-permission"), videoNames("/brand"));

        // 섹션 id 와 영상 이름이 같은 순서로 짝을 이룬다
        String html = mockMvc().perform(get("/brand/features")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<String> sections = find(html, "class=\"feature reveal\" id=\"([^\"]+)\"");
        assertEquals(8, sections.size());
        assertEquals(sections.stream().map(id -> "prometis-feature-" + id).toList(), videoNames("/brand/features"));
        assertEquals(8, find(html, "<video[^>]* aria-label=\"([^\"]+)\"").stream().distinct().count());

        // 첫 화면 포스터만 바로 받고 나머지는 지연 로딩한다
        assertEquals(List.of(), find(html, "<video[^>]* (poster)="));
    }

    private List<String> videoNames(String url) throws Exception {
        String html = mockMvc().perform(get(url)).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        List<String> names = find(html, "data-src=\"/brand/video/([^\"]+)\\.mp4\\?v=");
        for (String name : names) {
            assertNotNull(getClass().getResource("/static/brand/video/" + name + ".mp4"), name);
            assertNotNull(getClass().getResource("/static/brand/video/" + name + "-poster.jpg"), name);
            assertTrue(html.contains("poster=\"/brand/video/" + name + "-poster.jpg?v="), name);
        }
        return names;
    }

    private static List<String> find(String html, String regex) {
        return java.util.regex.Pattern.compile(regex).matcher(html).results().map(r -> r.group(1)).toList();
    }
}
