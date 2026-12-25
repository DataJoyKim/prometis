package com.prometis.appbuilder.mcp.preview;

import com.prometis.appbuilder.app.view.code.ObjectType;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseBody;

import java.util.Map;
import java.util.Optional;

/**
 * preview_view 미리보기 화면. 로그인 없이 토큰으로만 연다 (짧은 유효 시간, 한 번만 열림).
 * 주소가 /mcp/... 라 화면의 APPLICATION_ID 는 실제 애플리케이션이 아닌 'mcp' 가 되므로,
 * 화면 스크립트가 /{APPLICATION_ID}/workflow 를 불러도 고객 애플리케이션의 워크플로우가 실행되지 않는다.
 */
@Controller
@RequiredArgsConstructor
public class ViewPreviewController {
    private final ViewPreviewStore store;

    @GetMapping("/mcp/preview/{token}")
    public String page(@PathVariable("token") String token, Model model, HttpServletResponse response) {
        noStore(response);
        Optional<ViewPreview> preview = store.open(token);
        if(preview.isEmpty()) {
            response.setStatus(HttpStatus.GONE.value());
            return "mcp/preview-expired";
        }

        ViewPreview.Draft draft = preview.get().draft();
        model.addAttribute("objectCode", draft.objectCode());
        model.addAttribute("workflowResponses", draft.workflowResponses());
        model.addAttribute("expiresAt", preview.get().expiresAt().toString());
        if(draft.type() == ObjectType.FILE) {
            model.addAttribute("objectSource", draft.source());
            return "mcp/preview-file";
        }
        model.addAttribute("definitionUrl", "/mcp/preview/" + token + "/definition");
        return "mcp/preview-view";
    }

    @GetMapping("/mcp/preview/{token}/definition")
    @ResponseBody
    public ResponseEntity<Map<String, Object>> definition(@PathVariable("token") String token) {
        return store.definition(token)
                .filter(preview -> preview.draft().definition() != null)
                .map(preview -> ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(preview.draft().definition()))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.GONE).cacheControl(CacheControl.noStore()).build());
    }

    private static void noStore(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Robots-Tag", "noindex, nofollow");
    }
}
