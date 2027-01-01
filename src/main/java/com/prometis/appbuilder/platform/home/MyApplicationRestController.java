package com.prometis.appbuilder.platform.home;

import com.prometis.appbuilder.console.app.ApplicationManageException;
import com.prometis.appbuilder.console.app.ApplicationManageService;
import com.prometis.appbuilder.console.app.dto.ApplicationCreateRequest;
import com.prometis.appbuilder.platform.application.Application;
import com.prometis.appbuilder.security.domain.AuthenticatedUser;
import com.prometis.appbuilder.security.exception.SecurityBusinessException;
import com.prometis.appbuilder.security.service.AuthenticationService;
import com.prometis.appbuilder.security.token.TokenCookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 애플리케이션 콘솔 밖(/applications/manage)에서 쓰는 소유 애플리케이션 조회/생성/삭제 API.
 * 애플리케이션 콘솔의 /{applicationId}/console/api/application-manage 와 같은 동작이지만,
 * 아직 들어갈 콘솔이 정해지지 않은 상태라 applicationId 없이 로그인한 사용자 기준으로만 동작한다.
 * 애플리케이션 관리자(users.authority = APPLICATION_ADMIN)만 쓸 수 있다 (소유 개수는 max-owned-count 로 제한).
 */
@RestController
@RequestMapping("/api/my-applications")
public class MyApplicationRestController {
    @Autowired
    private ApplicationManageService applicationManageService;
    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private HomeService homeService;

    /**
     * 로그인한 사용자가 가입된(AppUser) 사용 중인 애플리케이션 목록. /applications 화면과 같은 목록이며,
     * 애플리케이션 콘솔 상단의 애플리케이션 전환 드롭다운이 쓴다. 애플리케이션 관리자가 아니어도 쓸 수 있다.
     */
    @GetMapping("/joined")
    public ResponseEntity<?> getJoinedList(HttpServletRequest httpRequest) {
        AuthenticatedUser user;
        try {
            user = authenticationService.authentication(TokenCookie.resolveAccessToken(httpRequest));
        }
        catch (SecurityBusinessException e) {
            return message(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.");
        }

        List<Application> joined = homeService.getJoinedApplications(user.getUserId());
        Set<String> consoleAccessibleIds = homeService.getConsoleAccessibleIds(user.getUserId(), joined);

        List<Map<String, Object>> applications = joined.stream()
                .map(application -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("applicationId", application.getApplicationId());
                    row.put("name", application.getName());
                    row.put("description", application.getDescription());
                    row.put("canAccessConsole", consoleAccessibleIds.contains(application.getApplicationId()));
                    return row;
                })
                .toList();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("applications", applications);
        body.put("canManageApplications", applicationManageService.canCreateApplication(user.getUserId()));
        return new ResponseEntity<>(body, HttpStatus.OK);
    }

    @GetMapping("")
    public ResponseEntity<?> getList(HttpServletRequest httpRequest) {
        AuthenticatedUser user;
        try {
            user = authenticationService.authentication(TokenCookie.resolveAccessToken(httpRequest));
        }
        catch (SecurityBusinessException e) {
            return message(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.");
        }
        if(!applicationManageService.canCreateApplication(user.getUserId())) {
            return message(HttpStatus.FORBIDDEN, ApplicationManageService.NOT_APPLICATION_ADMIN_MESSAGE);
        }

        return new ResponseEntity<>(applicationManageService.getOwnedApplications(user.getUserId()), HttpStatus.OK);
    }

    @PostMapping("")
    public ResponseEntity<?> create(HttpServletRequest httpRequest, @RequestBody ApplicationCreateRequest request) {
        AuthenticatedUser user;
        try {
            user = authenticationService.authentication(TokenCookie.resolveAccessToken(httpRequest));
        }
        catch (SecurityBusinessException e) {
            return message(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.");
        }
        if(!applicationManageService.canCreateApplication(user.getUserId())) {
            return message(HttpStatus.FORBIDDEN, ApplicationManageService.NOT_APPLICATION_ADMIN_MESSAGE);
        }

        try {
            Application saved = applicationManageService.create(user.getUserId(), request);
            return new ResponseEntity<>(saved, HttpStatus.OK);
        }
        catch (ApplicationManageException e) {
            return message(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    @DeleteMapping("/{targetApplicationId}")
    public ResponseEntity<?> delete(HttpServletRequest httpRequest,
                                    @PathVariable("targetApplicationId") String targetApplicationId,
                                    @RequestParam(name = "confirm", required = false) String confirm) {
        AuthenticatedUser user;
        try {
            user = authenticationService.authentication(TokenCookie.resolveAccessToken(httpRequest));
        }
        catch (SecurityBusinessException e) {
            return message(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다.");
        }
        if(!applicationManageService.canCreateApplication(user.getUserId())) {
            return message(HttpStatus.FORBIDDEN, ApplicationManageService.NOT_APPLICATION_ADMIN_MESSAGE);
        }

        try {
            applicationManageService.delete(user.getUserId(), targetApplicationId, confirm);
            return new ResponseEntity<>(HttpStatus.OK);
        }
        catch (ApplicationManageException e) {
            return message(HttpStatus.BAD_REQUEST, e.getMessage());
        }
    }

    private ResponseEntity<?> message(HttpStatus status, String message) {
        return new ResponseEntity<>(Map.of("message", message), status);
    }
}
