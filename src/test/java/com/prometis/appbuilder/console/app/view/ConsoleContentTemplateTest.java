package com.prometis.appbuilder.console.app.view;

import org.junit.jupiter.api.Test;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 앱 콘솔 화면(contents/content.html 안에 끼워 넣는 조각)이 실제 Thymeleaf 로 끝까지 렌더링되는지 본다.
 * 인라인 JS 의 [[ / [( 처럼 렌더링 중에 깨지면 브라우저에서는 200 에 ERR_INCOMPLETE_CHUNKED_ENCODING 만 보이므로 여기서 잡는다.
 */
class ConsoleContentTemplateTest {
    private static final String[] PAGES = {
            "workflow-builder",
            "workflow-sql",
            "workflow-entity",
            "workflow-message",
            "workflow-restclient",
            "workflow-notification",
            "workflow-code",
            "workflow-merge"
    };

    @Test
    void 워크플로우_빌더와_노드_상세설정_화면이_렌더링된다() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setCharacterEncoding("UTF-8");
        SpringTemplateEngine engine = new SpringTemplateEngine();
        engine.setTemplateResolver(resolver);

        for(String page : PAGES) {
            Context context = new Context();
            context.setVariable("contentPath", "console/app/contents/" + page);
            String html = engine.process("console/app/contents/content", context);

            assertTrue(html.contains("</html>"), page);
            assertTrue(!java.util.regex.Pattern.compile("\\sth:[a-z]").matcher(html).find(), page);
        }
    }
}
