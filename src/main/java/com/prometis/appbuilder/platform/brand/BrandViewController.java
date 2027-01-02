package com.prometis.appbuilder.platform.brand;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;

/**
 * Prometis 서비스 브랜드 사이트 (로그인 없이 누구나 본다).
 * 화면은 templates/brand/*.html, 문서는 templates/brand/docs/*.html, 정적 파일은 static/brand/** 에 있다.
 * /brand 는 최상위 경로라 platform.application.reserved-ids 에 brand 를 등록해 두었다 (애플리케이션ID와 겹치지 않도록).
 * 경로마다 따로 매핑해 /{applicationId}/... 패턴보다 항상 먼저 잡히게 한다.
 */
@Controller
public class BrandViewController {

    /** 문서 페이지 (templates/brand/docs/{slug}.html). 목록에 없는 주소는 404 */
    static final Set<String> DOC_PAGES = Set.of(
            "quickstart", "concepts",
            "datasource", "workflow", "nodes", "scripts", "screens", "rest-api", "scheduler", "security", "operations",
            "plugins");

    @GetMapping({"/brand", "/brand/"})
    public String home() {
        return "brand/index";
    }

    @GetMapping("/brand/solution")
    public String solution() {
        return "brand/solution";
    }

    /** 메뉴에는 없고 Solution 페이지에서 이어 보는 구조 설명 */
    @GetMapping("/brand/platform")
    public String platform() {
        return "brand/platform";
    }

    @GetMapping("/brand/features")
    public String features() {
        return "brand/features";
    }

    @GetMapping("/brand/use-cases")
    public String useCases() {
        return "brand/use-cases";
    }

    @GetMapping("/brand/about")
    public String about() {
        return "brand/about";
    }

    @GetMapping("/brand/start")
    public String start() {
        return "brand/start";
    }

    @GetMapping({"/brand/docs", "/brand/docs/"})
    public String docs() {
        return "brand/docs/index";
    }

    @GetMapping("/brand/docs/{slug}")
    public String doc(@PathVariable String slug) {
        if(!DOC_PAGES.contains(slug)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "brand/docs/" + slug;
    }
}
