package com.prometis.appbuilder.ai.setting;

import com.prometis.appbuilder.ai.AiException;
import com.prometis.appbuilder.ai.chat.AiConversationRepository;
import com.prometis.appbuilder.ai.llm.LlmClient;
import com.prometis.appbuilder.ai.llm.LlmProvider;
import com.prometis.appbuilder.app.security.appuser.AppUser;
import com.prometis.appbuilder.app.security.appuser.AppUserRepository;
import com.prometis.appbuilder.console.app.deploy.DeployTokenCipher;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 애플리케이션별 AI 업체 / 모델 / API 키. 바꾸는 것은 애플리케이션 관리자만 한다.
 */
@Service
public class AiSettingService {
    private static final int MAX_KEY_LENGTH = 1000;

    private final AiSettingRepository repository;
    private final AiConversationRepository conversationRepository;
    private final AppUserRepository appUserRepository;
    private final DeployTokenCipher cipher;
    private final Map<LlmProvider, LlmClient> clients = new EnumMap<>(LlmProvider.class);

    public AiSettingService(AiSettingRepository repository, AiConversationRepository conversationRepository, AppUserRepository appUserRepository, DeployTokenCipher cipher, List<LlmClient> clients) {
        this.repository = repository;
        this.conversationRepository = conversationRepository;
        this.appUserRepository = appUserRepository;
        this.cipher = cipher;
        clients.forEach(client -> this.clients.put(client.provider(), client));
    }

    /** 지금 설정으로 모델을 부르는 데 필요한 것 */
    public record Connection(LlmClient client, String model, String apiKey) {
    }

    public Optional<AiSetting> find(String applicationId) {
        return repository.findByApplicationId(applicationId);
    }

    public Connection connect(String applicationId) {
        AiSetting setting = find(applicationId)
                .orElseThrow(() -> AiException.badRequest("AI 설정이 없습니다. 업체와 API 키를 먼저 등록해주세요."));
        return new Connection(clients.get(LlmProvider.of(setting.getProvider())), setting.getModel(), cipher.decrypt(setting.getEncryptedApiKey()));
    }

    public List<String> models(String applicationId, Long userId, String providerName, String apiKey) {
        requireAppAdmin(applicationId, userId);
        LlmProvider provider = LlmProvider.of(providerName);
        return clients.get(provider).listModels(keyOf(applicationId, provider, apiKey));
    }

    // 저장하기 전에 업체에 키를 확인한다. 틀리면 LlmException 으로 이유를 알린다
    // temporaryOnly 를 안 보내면(null) 지금 값을 그대로 둔다
    public AiSetting save(String applicationId, Long userId, String providerName, String model, String apiKey, Boolean temporaryOnly) {
        requireAppAdmin(applicationId, userId);
        LlmProvider provider = LlmProvider.of(providerName);
        String modelId = model == null ? "" : model.trim();
        if(modelId.isEmpty() && provider.defaultModel() != null) {
            modelId = provider.defaultModel();
        }
        if(!modelId.matches("[A-Za-z0-9._:/@-]{1,200}")) {
            throw AiException.badRequest("모델을 골라주세요.");
        }

        String key = keyOf(applicationId, provider, apiKey);
        clients.get(provider).listModels(key);

        AiSetting setting = find(applicationId).orElseGet(() -> AiSetting.builder().applicationId(applicationId).build());
        setting.change(provider, modelId, cipher.encrypt(key), hint(key), temporaryOnly == null ? setting.isTemporaryOnly() : temporaryOnly);
        setting = repository.save(setting);
        conversationRepository.enforceTemporaryOnly(LocalDateTime.now());
        return setting;
    }

    public void delete(String applicationId, Long userId) {
        requireAppAdmin(applicationId, userId);
        find(applicationId).ifPresent(repository::delete);
    }

    // 키를 비워 보내면 저장된 키를 쓴다. 업체가 바뀌면 그 업체의 키가 있어야 한다
    private String keyOf(String applicationId, LlmProvider provider, String apiKey) {
        String key = apiKey == null ? "" : apiKey.trim();
        if(key.length() > MAX_KEY_LENGTH) {
            throw AiException.badRequest("API 키가 너무 깁니다.");
        }
        if(!key.isEmpty()) {
            return key;
        }
        return find(applicationId).filter(saved -> saved.getProvider().equals(provider.name()))
                .map(saved -> cipher.decrypt(saved.getEncryptedApiKey()))
                .orElseThrow(() -> AiException.badRequest(provider.label() + " API 키를 입력해주세요."));
    }

    public boolean isAppAdmin(String applicationId, Long userId) {
        return appUserRepository.findByUserIdAndApplicationIdAndAuthority(userId, applicationId, AppUser.AUTHORITY_APPLICATION_ADMIN).isPresent();
    }

    private void requireAppAdmin(String applicationId, Long userId) {
        if(!isAppAdmin(applicationId, userId)) {
            throw AiException.forbidden("AI 설정은 이 애플리케이션의 관리자만 바꿀 수 있습니다.");
        }
    }

    private static String hint(String key) {
        return key.length() < 16 ? "••••" : key.substring(0, 6) + "…" + key.substring(key.length() - 4);
    }
}
