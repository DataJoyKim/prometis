package com.prometis.appbuilder.console.app;

import com.prometis.appbuilder.app.security.appuser.AppUser;
import com.prometis.appbuilder.app.security.appuser.AppUserRepository;
import com.prometis.appbuilder.app.security.appuser.AppUserService;
import com.prometis.appbuilder.app.security.company.Company;
import com.prometis.appbuilder.app.security.company.CompanyRepository;
import com.prometis.appbuilder.console.app.dto.ApplicationCreateRequest;
import com.prometis.appbuilder.console.app.dto.OwnedApplicationsResponse;
import com.prometis.appbuilder.platform.application.Application;
import com.prometis.appbuilder.platform.application.ApplicationIdPolicy;
import com.prometis.appbuilder.platform.application.ApplicationOwnershipProperties;
import com.prometis.appbuilder.platform.application.ApplicationPurgeService;
import com.prometis.appbuilder.platform.application.ApplicationRepository;
import com.prometis.appbuilder.platform.application.ApplicationStatus;
import com.prometis.appbuilder.platform.user.User;
import com.prometis.appbuilder.platform.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;

/**
 * 애플리케이션 콘솔에서 애플리케이션 관리자가 자신이 소유한(APPLICATION_ADMIN 인) 애플리케이션을 조회/생성/삭제한다.
 * 생성한 사용자는 그 애플리케이션의 관리자가 되며, 소유 개수는 platform.application.max-owned-count 를 넘을 수 없다.
 * 생성할 때 첫 회사를 함께 등록하고 생성한 사용자를 그 회사 소속으로 둔다.
 * 애플리케이션을 만들 수 있는 사람은 users.authority 가 APPLICATION_ADMIN 인 사용자뿐이다 (공개 가입으로 가입하면 받는다).
 */
@Service
@RequiredArgsConstructor
@EnableConfigurationProperties(ApplicationOwnershipProperties.class)
public class ApplicationManageService {
    public static final String NOT_APPLICATION_ADMIN_MESSAGE = "애플리케이션 관리자 권한이 있는 사용자만 애플리케이션을 만들 수 있습니다.";

    public static final String CONFIRM_MISMATCH_MESSAGE = "확인용으로 입력한 애플리케이션ID가 일치하지 않습니다.";

    private final ApplicationRepository applicationRepository;
    private final AppUserRepository appUserRepository;
    private final AppUserService appUserService;
    private final ApplicationIdPolicy applicationIdPolicy;
    private final ApplicationOwnershipProperties ownershipProperties;
    private final UserRepository userRepository;
    private final ApplicationPurgeService applicationPurgeService;
    private final CompanyRepository companyRepository;

    @Transactional(readOnly = true)
    public OwnedApplicationsResponse getOwnedApplications(Long userId) {
        List<Application> applications = findOwnedApplications(userId);

        String notCreatableReason = null;
        if(!canCreateApplication(userId)) {
            notCreatableReason = NOT_APPLICATION_ADMIN_MESSAGE;
        }
        else if(applications.size() >= ownershipProperties.maxOwnedCount()) {
            notCreatableReason = maxOwnedMessage();
        }

        return OwnedApplicationsResponse.builder()
                .applications(applications)
                .maxOwnedCount(ownershipProperties.maxOwnedCount())
                .creatable(notCreatableReason == null)
                .notCreatableReason(notCreatableReason)
                .build();
    }

    @Transactional
    public Application create(Long userId, ApplicationCreateRequest request) throws ApplicationManageException {
        if(!canCreateApplication(userId)) {
            throw new ApplicationManageException(NOT_APPLICATION_ADMIN_MESSAGE);
        }
        if(findOwnedApplications(userId).size() >= ownershipProperties.maxOwnedCount()) {
            throw new ApplicationManageException(maxOwnedMessage());
        }

        String applicationId = request.getApplicationId() == null ? null : request.getApplicationId().trim();
        String idError = applicationIdPolicy.validate(applicationId);
        if(idError != null) {
            throw new ApplicationManageException(idError);
        }
        if(applicationRepository.findByApplicationId(applicationId).isPresent()) {
            throw new ApplicationManageException("이미 존재하는 애플리케이션ID입니다.");
        }
        if(request.getName() == null || request.getName().isBlank()) {
            throw new ApplicationManageException("애플리케이션명을 입력해주세요.");
        }
        String companyName = requireText(request.getCompanyName(), "회사명", 200);
        String companyCode = requireText(request.getCompanyCode(), "회사코드", 100);

        Application saved = applicationRepository.save(Application.builder()
                .applicationId(applicationId)
                .name(request.getName().trim())
                .status(ApplicationStatus.ACTIVE.name())
                .description(request.getDescription())
                .build());

        // 예전에 지운 같은 ID 의 애플리케이션 회사가 남아 있을 수 있다 (딸린 데이터까지 지우기 전에 삭제한 경우)
        if(companyRepository.findByApplicationIdAndCompanyCode(applicationId, companyCode).isEmpty()) {
            companyRepository.save(Company.builder()
                    .applicationId(applicationId)
                    .companyCode(companyCode)
                    .companyName(companyName)
                    .orderNum(1)
                    .build());
        }

        appUserService.joinApplication(applicationId, userId, AppUser.AUTHORITY_APPLICATION_ADMIN, companyCode);

        return saved;
    }

    private static String requireText(String value, String label, int maxLength) throws ApplicationManageException {
        if(value == null || value.isBlank()) {
            throw new ApplicationManageException(label + ("회사명".equals(label) ? "을" : "를") + " 입력해주세요.");
        }

        String text = value.trim();
        if(text.length() > maxLength) {
            throw new ApplicationManageException(label + "은(는) " + maxLength + "자까지 입력할 수 있습니다.");
        }
        return text;
    }

    /**
     * 애플리케이션을 딸린 데이터까지 모두 지운다. 그 애플리케이션의 관리자(AppUser APPLICATION_ADMIN)면 누구나 할 수 있다.
     *
     * @param confirmApplicationId 사용자가 확인용으로 직접 입력한 애플리케이션ID. applicationId 와 같아야 한다
     */
    public void delete(Long userId, String applicationId, String confirmApplicationId) throws ApplicationManageException {
        boolean owned = findOwnedApplications(userId).stream()
                .anyMatch(application -> application.getApplicationId().equals(applicationId));
        if(!owned) {
            throw new ApplicationManageException("관리자로 지정된 애플리케이션만 삭제할 수 있습니다.");
        }
        if(!applicationId.equals(confirmApplicationId)) {
            throw new ApplicationManageException(CONFIRM_MISMATCH_MESSAGE);
        }

        applicationPurgeService.purge(applicationId);
    }

    private String maxOwnedMessage() {
        return "애플리케이션은 최대 " + ownershipProperties.maxOwnedCount() + "개까지 소유할 수 있습니다.";
    }

    /** users.authority 가 APPLICATION_ADMIN 인 사용자만 애플리케이션을 만들고 /applications/manage 에 들어갈 수 있다 */
    @Transactional(readOnly = true)
    public boolean canCreateApplication(Long userId) {
        return userId != null && userRepository.findByIdAndAuthority(userId, User.AUTHORITY_APPLICATION_ADMIN).isPresent();
    }

    private List<Application> findOwnedApplications(Long userId) {
        List<String> applicationIds = appUserRepository.findByUserIdAndAuthority(userId, AppUser.AUTHORITY_APPLICATION_ADMIN).stream()
                .map(AppUser::getApplicationId)
                .toList();

        if(applicationIds.isEmpty()) {
            return List.of();
        }

        return applicationRepository.findByApplicationIdIn(applicationIds).stream()
                .sorted(Comparator.comparing(Application::getId))
                .toList();
    }
}
