package com.prometis.appbuilder.ai.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.prometis.appbuilder.ai.AiException;
import com.prometis.appbuilder.ai.AiProperties;
import com.prometis.appbuilder.ai.document.AiDocument;
import com.prometis.appbuilder.ai.document.AiDocumentRepository;
import com.prometis.appbuilder.ai.document.AiDocuments;
import com.prometis.appbuilder.ai.document.DocumentTextExtractor;
import com.prometis.appbuilder.ai.llm.*;
import com.prometis.appbuilder.ai.setting.AiSetting;
import com.prometis.appbuilder.ai.setting.AiSettingService;
import com.prometis.appbuilder.app.log.AccessLogWriter;
import com.prometis.appbuilder.app.view.ViewObjectRepository;
import com.prometis.appbuilder.app.view.code.ObjectType;
import com.prometis.appbuilder.app.view.domain.ViewObject;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFile;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFolder;
import com.prometis.appbuilder.console.app.deploy.dsl.DslIssue;
import com.prometis.appbuilder.console.app.deploy.dsl.ViewContentRule;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * 화면빌더 AI Chat. 질문을 받으면 답 행을 RUNNING 으로 만들고 바로 돌려준 뒤 뒤에서 처리한다.
 * 처리하는 동안 1초마다 진행 상황을 그 행에 쓰고, 화면은 행을 읽어 보여준다.
 */
@Slf4j
@Service
@EnableConfigurationProperties(AiProperties.class)
public class AiChatService {
    private static final int MAX_FIX_ROUNDS = 2;
    // 적용을 안내하거나 컴포넌트 JSON 을 그대로 적은 답
    private static final Pattern PROMISES_DRAFT = Pattern.compile("적용|\\bapply\\b|\"type\"\\s*:", Pattern.CASE_INSENSITIVE);
    private static final int MAX_CONTEXT_LENGTH = 80_000;
    private static final int MAX_ERROR_LENGTH = 1000;

    private final AiConversationRepository conversationRepository;
    private final AiChatMessageRepository messageRepository;
    private final AiUserPreferenceRepository preferenceRepository;
    private final AiDocumentRepository documentRepository;
    private final DocumentTextExtractor documentExtractor;
    private final AiConversationCleaner cleaner;
    private final ViewObjectRepository viewObjectRepository;
    private final AiSettingService settingService;
    private final AiDraftService draftService;
    private final AiToolbox toolbox;
    private final AiPrompt prompt;
    private final AiProperties properties;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate tx;

    private final ExecutorService executor;
    private final ScheduledExecutorService ticker;
    private final Map<Long, AiChatRun> runs = new ConcurrentHashMap<>();

    public AiChatService(AiConversationRepository conversationRepository, AiChatMessageRepository messageRepository,
                         AiUserPreferenceRepository preferenceRepository, AiDocumentRepository documentRepository,
                         DocumentTextExtractor documentExtractor, AiConversationCleaner cleaner,
                         ViewObjectRepository viewObjectRepository, AiSettingService settingService, AiDraftService draftService,
                         AiToolbox toolbox, AiPrompt prompt, AiProperties properties, ObjectMapper objectMapper,
                         PlatformTransactionManager transactionManager) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.preferenceRepository = preferenceRepository;
        this.documentRepository = documentRepository;
        this.documentExtractor = documentExtractor;
        this.cleaner = cleaner;
        this.viewObjectRepository = viewObjectRepository;
        this.settingService = settingService;
        this.draftService = draftService;
        this.toolbox = toolbox;
        this.prompt = prompt;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.tx = new TransactionTemplate(transactionManager);
        // 기다리는 줄을 두지 않는다. 꽉 차면 바로 알린다
        this.executor = new ThreadPoolExecutor(0, properties.maxConcurrentRuns(), 60, TimeUnit.SECONDS, new SynchronousQueue<>(), threads("ai-chat"));
        this.ticker = Executors.newSingleThreadScheduledExecutor(threads("ai-chat-progress"));
        this.ticker.scheduleWithFixedDelay(this::tick, 1, 1, TimeUnit.SECONDS);
    }

    private static ThreadFactory threads(String name) {
        return task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        };
    }

    @PreDestroy
    void shutdown() {
        runs.values().forEach(run -> run.stop(false));
        ticker.shutdownNow();
        executor.shutdown();
    }

    // ================= 조회 =================

    /**
     * @param inspection  처리 중이거나 초안이 없으면 null
     * @param temporary   이 대화의 (아직 없으면 새로 시작할 때의) 보관 방식
     * @param expiresInMs 임시 대화가 지워질 때까지 남은 시간. 해당 없으면 null
     */
    public record State(List<AiChatMessage> messages, List<AiDocument.Summary> documents, boolean running, AiDraftService.Inspection inspection, boolean temporary, Long expiresInMs) {
    }

    public State state(String applicationId, String objectCode, Long userId, long fromMessageId) {
        AiConversation conversation = find(applicationId, objectCode, userId).orElse(null);
        if(conversation == null) {
            return new State(List.of(), List.of(), false, null, temporaryByDefault(applicationId, userId), null);
        }
        failStale(conversation.getId());
        boolean running = messageRepository.existsByConversationIdAndStatus(conversation.getId(), AiChatMessage.RUNNING);
        List<AiChatMessage> messages = messageRepository.findByConversationIdAndIdGreaterThanEqualOrderById(conversation.getId(), fromMessageId);
        // running 을 읽은 뒤에 끝났을 수도 있다. 그때는 다음 조회에서 초안까지 보여준다
        AiDraft draft = running ? new AiDraft() : readDraft(conversation.getDraft());
        return new State(messages, documentRepository.findSummaries(conversation.getId()), running, draft.isEmpty() ? null : draftService.inspect(applicationId, draft),
                conversation.isTemporary(), running ? null : expiresInMs(conversation));
    }

    private Long expiresInMs(AiConversation conversation) {
        return !conversation.isTemporary() || conversation.getLastUsedAt() == null ? null
                : Math.max(0, Duration.between(LocalDateTime.now(), conversation.getLastUsedAt().plus(properties.temporaryRetention())).toMillis());
    }

    private Optional<AiConversation> find(String applicationId, String objectCode, Long userId) {
        return conversationRepository.findByApplicationIdAndObjectCodeAndUserId(applicationId, objectCode, userId)
                .filter(conversation -> !cleaner.deleteIfExpired(conversation));
    }

    // ================= 보관 방식 =================

    private boolean isTemporaryOnly(String applicationId) {
        return settingService.find(applicationId).map(AiSetting::isTemporaryOnly).orElse(false);
    }

    private boolean temporaryByDefault(String applicationId, Long userId) {
        return isTemporaryOnly(applicationId)
                || preferenceRepository.findByApplicationIdAndUserId(applicationId, userId).map(AiUserPreference::getTemporary).orElse(false);
    }

    /** 지금 화면의 대화를 바꾸고, 앞으로 시작하는 대화의 기본값으로 기억한다. 다른 화면의 대화는 그대로 둔다 */
    public void changeRetention(String applicationId, String objectCode, Long userId, boolean temporary) {
        if(!temporary && isTemporaryOnly(applicationId)) {
            throw AiException.forbidden("이 애플리케이션은 임시 대화만 쓸 수 있습니다.");
        }
        find(applicationId, objectCode, userId).ifPresent(conversation ->
                tx.executeWithoutResult(status -> conversationRepository.changeTemporary(conversation.getId(), temporary, LocalDateTime.now())));
        if(preferenceRepository.change(applicationId, userId, temporary) == 0) {
            try {
                preferenceRepository.save(AiUserPreference.builder().applicationId(applicationId).userId(userId).temporary(temporary).build());
            }
            catch (DataIntegrityViolationException e) {
                // 다른 탭에서 동시에 만들었다
                preferenceRepository.change(applicationId, userId, temporary);
            }
        }
    }

    private void failStale(Long conversationId) {
        tx.executeWithoutResult(status -> messageRepository.failStale(conversationId, LocalDateTime.now().minusSeconds(AiConversationCleaner.STALE_SECONDS),
                "처리하던 서버가 중단되어 답을 마치지 못했습니다. 다시 요청해주세요."));
    }

    // ================= 질문 =================

    public Long start(String applicationId, String objectCode, Long userId, String text) {
        String question = text == null ? "" : text.strip();
        if(question.isEmpty()) {
            throw AiException.badRequest("요청할 내용을 입력해주세요.");
        }
        if(question.length() > properties.maxMessageLength()) {
            throw AiException.badRequest("한 번에 " + properties.maxMessageLength() + "자까지 보낼 수 있습니다.");
        }
        requireView(applicationId, objectCode);
        AiSettingService.Connection connection = settingService.connect(applicationId);

        Long conversationId = conversationId(applicationId, objectCode, userId);
        failStale(conversationId);
        AiChatMessage answer = locked(conversationId, conversation -> {
            LocalDateTime now = LocalDateTime.now();
            conversation.use(now);
            if(isTemporaryOnly(applicationId)) {
                conversation.keepTemporarily();
            }
            messageRepository.save(message(conversation, AiChatMessage.ROLE_USER, AiChatMessage.DONE, question, now));
            return messageRepository.save(message(conversation, AiChatMessage.ROLE_ASSISTANT, AiChatMessage.RUNNING, "", now));
        });

        AiChatRun run = new AiChatRun(answer.getId(), conversationId, applicationId, objectCode, userId, Instant.now().plus(properties.runTimeout()));
        runs.put(run.messageId, run);
        try {
            executor.execute(() -> process(run, connection, question));
        }
        catch (RejectedExecutionException e) {
            runs.remove(run.messageId);
            String error = "지금 처리 중인 요청이 많습니다. 잠시 뒤에 다시 시도해주세요.";
            finish(run, AiChatMessage.FAILED, "", List.of(), error, 0, 0);
            throw new AiException(503, error);
        }
        return answer.getId();
    }

    private Long conversationId(String applicationId, String objectCode, Long userId) {
        return find(applicationId, objectCode, userId).map(AiConversation::getId).orElseGet(() -> {
            try {
                return conversationRepository.save(AiConversation.builder()
                        .applicationId(applicationId).objectCode(objectCode).userId(userId)
                        .temporary(temporaryByDefault(applicationId, userId)).usedDate(LocalDate.now()).lastUsedAt(LocalDateTime.now()).build()).getId();
            }
            catch (DataIntegrityViolationException e) {
                // 다른 탭에서 동시에 만들었다
                return find(applicationId, objectCode, userId).map(AiConversation::getId).orElseThrow(() -> e);
            }
        });
    }

    // 대화를 잠그고, 처리 중인 질문이 없을 때만 실행한다
    private <T> T locked(Long conversationId, Function<AiConversation, T> action) {
        return tx.execute(status -> {
            AiConversation conversation = conversationRepository.lock(conversationId)
                    .orElseThrow(() -> AiException.conflict("대화가 지워졌습니다. 새로고침해주세요."));
            if(messageRepository.existsByConversationIdAndStatus(conversationId, AiChatMessage.RUNNING)) {
                throw AiException.conflict("AI 가 아직 답하고 있습니다. 끝난 뒤에 다시 시도해주세요.");
            }
            return action.apply(conversation);
        });
    }

    private static AiChatMessage message(AiConversation conversation, String role, String status, String content, LocalDateTime now) {
        return AiChatMessage.builder()
                .applicationId(conversation.getApplicationId()).conversationId(conversation.getId())
                .role(role).status(status).content(content)
                .cancelRequested(false).heartbeatAt(now).createdAt(now).createdDate(now.toLocalDate())
                .build();
    }

    public void cancel(String applicationId, String objectCode, Long userId) {
        find(applicationId, objectCode, userId).ifPresent(conversation -> {
            tx.executeWithoutResult(status -> messageRepository.requestCancel(conversation.getId()));
            runs.values().stream().filter(run -> run.conversationId.equals(conversation.getId())).forEach(run -> run.stop(false));
        });
    }

    /** 대화와 초안을 지우고 새로 시작한다 */
    public void clear(String applicationId, String objectCode, Long userId) {
        find(applicationId, objectCode, userId).ifPresent(conversation -> locked(conversation.getId(), locked -> {
            messageRepository.deleteByConversationId(locked.getId());
            documentRepository.deleteByConversationId(locked.getId());
            conversationRepository.delete(locked);
            return null;
        }));
    }

    // ================= 첨부 문서 =================

    /** 문서에서 글자를 뽑아 이 대화에 붙인다. 원본은 저장하지 않는다 */
    public AiDocument.Summary addDocument(String applicationId, String objectCode, Long userId, MultipartFile file) {
        requireView(applicationId, objectCode);
        if(file.getSize() > properties.maxDocumentSize().toBytes()) {
            throw AiException.badRequest("문서는 " + properties.maxDocumentSize().toMegabytes() + "MB 까지 올릴 수 있습니다.");
        }
        // 브라우저에 따라 경로가 붙어 온다
        String fileName = Objects.requireNonNullElse(file.getOriginalFilename(), "").replaceAll("^.*[/\\\\]", "").replaceAll("\\p{Cntrl}", "").strip();
        if(fileName.isEmpty() || fileName.length() > 255) {
            throw AiException.badRequest("파일 이름이 없거나 너무 깁니다.");
        }
        DocumentTextExtractor.Extracted extracted;
        try {
            extracted = documentExtractor.extract(fileName, file.getBytes());
        }
        catch (IOException e) {
            throw AiException.badRequest("파일을 받지 못했습니다. 다시 올려주세요.");
        }
        AiDocument document = locked(conversationId(applicationId, objectCode, userId), conversation -> {
            if(documentRepository.countByConversationId(conversation.getId()) >= properties.maxDocuments()) {
                throw AiException.badRequest("문서는 대화 하나에 " + properties.maxDocuments() + "개까지 첨부할 수 있습니다.");
            }
            LocalDateTime now = LocalDateTime.now();
            conversation.use(now);
            if(isTemporaryOnly(applicationId)) {
                conversation.keepTemporarily();
            }
            return documentRepository.save(AiDocument.builder()
                    .applicationId(applicationId).conversationId(conversation.getId()).fileName(fileName)
                    .content(extracted.text()).textLength(extracted.text().length()).notice(extracted.notice()).createdAt(now).build());
        });
        return new AiDocument.Summary(document.getId(), document.getFileName(), document.getTextLength(), document.getNotice());
    }

    public void removeDocument(String applicationId, String objectCode, Long userId, Long documentId) {
        find(applicationId, objectCode, userId).ifPresent(conversation -> locked(conversation.getId(),
                locked -> documentRepository.deleteOne(documentId, locked.getId())));
    }

    private void requireView(String applicationId, String objectCode) {
        ViewObject view = viewObjectRepository.findByApplicationIdAndObjectCode(applicationId, objectCode)
                .orElseThrow(() -> new AiException(404, "화면이 없습니다."));
        if(view.getType() == ObjectType.FILE) {
            throw AiException.badRequest("파일 유형 화면에서는 AI Chat 을 쓸 수 없습니다.");
        }
    }

    // ================= 초안 =================

    public void discardDraft(String applicationId, String objectCode, Long userId) {
        find(applicationId, objectCode, userId).ifPresent(conversation -> locked(conversation.getId(), locked -> {
            messageRepository.save(message(locked, AiChatMessage.ROLE_EVENT, AiChatMessage.DONE, "초안을 버렸습니다.", LocalDateTime.now()));
            return conversationRepository.updateDraft(locked.getId(), null);
        }));
    }

    public AiDraftService.Applied applyDraft(String applicationId, String objectCode, Long userId, String version, boolean force) {
        AiConversation found = find(applicationId, objectCode, userId).orElseThrow(() -> AiException.badRequest("적용할 초안이 없습니다."));
        // 대화 행을 잠근 채 반영해 같은 초안이 두 번 적용되지 않게 한다. 반영과 초안 비우기는 한 트랜잭션이다
        AiDraftService.Written written = locked(found.getId(), conversation -> {
            AiDraftService.Written applied = draftService.apply(applicationId, readDraft(conversation.getDraft()), version, force);
            messageRepository.save(message(conversation, AiChatMessage.ROLE_EVENT, AiChatMessage.DONE,
                    "초안을 적용했습니다: " + String.join(", ", applied.changed()), LocalDateTime.now()));
            conversationRepository.updateDraft(conversation.getId(), null);
            return applied;
        });
        return draftService.finish(applicationId, written);
    }

    public AiDraft draft(String applicationId, String objectCode, Long userId) {
        return find(applicationId, objectCode, userId).map(conversation -> readDraft(conversation.getDraft())).orElseGet(AiDraft::new);
    }

    private AiDraft readDraft(String json) {
        return json == null || json.isBlank() ? new AiDraft() : readJson(json, new TypeReference<>() { });
    }

    private <T> T readJson(String json, TypeReference<T> type) {
        try {
            return objectMapper.readValue(json, type);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException("저장된 AI 대화를 읽지 못했습니다.", e);
        }
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        }
        catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    // ================= 처리 =================

    private void process(AiChatRun run, AiSettingService.Connection connection, String question) {
        AiToolbox.Context context = null;
        long[] tokens = new long[2];
        try {
            AiDraft draft = draft(run.applicationId, run.objectCode, run.userId);
            context = new AiToolbox.Context(run.applicationId, run.userId, draft,
                    new AiDocuments(documentRepository.findByConversationIdOrderById(run.conversationId)));
            String error = converse(run, connection, question, context, tokens);
            finish(run, error == null ? AiChatMessage.DONE : AiChatMessage.FAILED, run.text(), context.scripts, error, tokens[0], tokens[1]);
        }
        catch (RuntimeException e) {
            List<AiSqlScript> scripts = context == null ? List.of() : context.scripts;
            AiChatRun.StoppedException stopped = stopOf(run, e);
            if(stopped != null && !stopped.timeout()) {
                finish(run, AiChatMessage.CANCELED, run.text(), scripts, "중지했습니다.", tokens[0], tokens[1]);
            }
            else if(stopped != null) {
                finish(run, AiChatMessage.FAILED, run.text(), scripts, "시간 제한(" + properties.runTimeout().toMinutes() + "분)을 넘어 멈췄습니다. 요청을 나눠서 다시 해주세요.", tokens[0], tokens[1]);
            }
            else if(e instanceof LlmException || e instanceof AiException) {
                log.warn("AI Chat 실패 [{} / {}]: {}", run.applicationId, run.objectCode, e.getMessage());
                finish(run, AiChatMessage.FAILED, run.text(), scripts, e.getMessage(), tokens[0], tokens[1]);
            }
            else {
                log.error("AI Chat 처리 오류 [{} / {}]", run.applicationId, run.objectCode, e);
                finish(run, AiChatMessage.FAILED, run.text(), scripts, "처리 중에 오류가 발생했습니다. 다시 시도해주세요.", tokens[0], tokens[1]);
            }
        }
        finally {
            runs.remove(run.messageId);
        }
    }

    // 중지하면 기다리던 호출이 여러 모양의 예외로 끝나므로 예외가 아니라 중지 여부로 가린다
    private static AiChatRun.StoppedException stopOf(AiChatRun run, RuntimeException e) {
        if(e instanceof AiChatRun.StoppedException stopped) {
            return stopped;
        }
        try {
            run.check();
            return null;
        }
        catch (AiChatRun.StoppedException stopped) {
            return stopped;
        }
    }

    /** @return 답을 마치지 못한 이유. 마쳤으면 null */
    private String converse(AiChatRun run, AiSettingService.Connection connection, String question, AiToolbox.Context context, long[] tokens) {
        List<LlmRequest.Turn> history = new ArrayList<>();
        String events = history(run, history);
        String userText = contextOf(run, context.draft) + context.documents.describe() + events + question;

        try (LlmSession session = connection.client().open(new LlmRequest(connection.apiKey(), connection.model(), prompt.system(), history, toolbox.tools()))) {
            LlmReply reply = ask(run, tokens, () -> session.sendUser(userText, run::appendText));
            int fixRounds = 0;
            boolean draftChecked = false;
            for(int step = 1; ; step++) {
                switch (reply.stop()) {
                    case LENGTH -> {
                        return "답이 너무 길어 중간에 끊겼습니다. 지금까지 만든 초안은 남아 있습니다. 이어서 해 달라고 하거나 요청을 나눠주세요.";
                    }
                    case REFUSED -> {
                        return "AI 업체의 안전 정책으로 답하지 않았습니다. 요청을 바꿔 다시 시도해주세요.";
                    }
                    case END -> {
                        AiDraftService.Inspection inspection = draftService.inspect(run.applicationId, context.draft);
                        if(step >= properties.maxSteps()) {
                            return null;
                        }
                        // 마쳤다고 해도 오류가 남아 있으면 적용할 수 없고, 화면 구조 경고가 있으면 모양이 깨지므로 고치게 한다
                        if(inspection.issues().stream().anyMatch(issue -> issue.isError() || ViewContentRule.isContentIssue(issue)) && fixRounds < MAX_FIX_ROUNDS) {
                            fixRounds++;
                            reply = ask(run, tokens, () -> session.sendUser("[자동 검증] 초안에 고칠 문제가 남아 있습니다. ERROR 가 있으면 적용할 수 없습니다. 고친 뒤 사용자에게 할 최종 답을 다시 쓰세요.\n\n"
                                    + AiToolbox.describe(inspection), run::appendText));
                        }
                        // 초안이 없으면 [적용] 버튼도 없다. 만들지 않고 만들었다고 답했거나 코드만 적은 답을 바로잡는다
                        else if(!draftChecked && inspection.changes().isEmpty() && PROMISES_DRAFT.matcher(run.text()).find()) {
                            draftChecked = true;
                            reply = ask(run, tokens, () -> session.sendUser("[자동 확인] 지금은 적용할 초안이 없어 사용자 화면에 [적용] 버튼이 보이지 않습니다. "
                                    + "사용자의 요청이 화면이나 워크플로우를 만들거나 고치는 것이면 write_files / edit_file 로 초안을 쓰고 최종 답을 다시 쓰세요. "
                                    + "이미 적용했거나 바꿀 것이 없으면 적용하라는 안내와 DSL 코드를 빼고 최종 답을 다시 쓰세요. 이 확인 메시지는 사용자에게 언급하지 마세요.", run::appendText));
                        }
                        else {
                            return null;
                        }
                    }
                    case TOOLS -> {
                        if(step >= properties.maxSteps()) {
                            return "작업 단계가 너무 많아 멈췄습니다. 지금까지 만든 초안은 남아 있습니다. 이어서 해 달라고 해주세요.";
                        }
                        List<LlmToolResult> results = runTools(run, context, reply.toolCalls());
                        reply = ask(run, tokens, () -> session.sendToolResults(results, run::appendText));
                    }
                }
            }
        }
    }

    private LlmReply ask(AiChatRun run, long[] tokens, Callable<LlmReply> call) {
        // 도구를 부르기 전에 한 말은 지나간 진행 상황이다. 마지막 답만 남긴다
        run.beginWait();
        try {
            run.setText("");
            LlmReply reply = call.call();
            // 조각으로 받은 글보다 완성된 답이 정확하다
            run.setText(reply.text());
            tokens[0] += reply.inputTokens();
            tokens[1] += reply.outputTokens();
            return reply;
        }
        catch (RuntimeException e) {
            throw e;
        }
        catch (Exception e) {
            throw new IllegalStateException(e);
        }
        finally {
            run.endWait();
        }
    }

    private List<LlmToolResult> runTools(AiChatRun run, AiToolbox.Context context, List<LlmToolCall> calls) {
        List<LlmToolResult> results = new ArrayList<>();
        for(LlmToolCall call : calls) {
            run.check();
            run.startStep(toolbox.step(call, "RUNNING"));
            String before = context.draft.version();
            LlmToolResult result = toolbox.run(context, call);
            if(!context.draft.version().equals(before)) {
                saveDraft(run.conversationId, context.draft);
            }
            run.finishStep(toolbox.step(call, result.error() ? "ERROR" : "DONE"));
            results.add(result);
        }
        return results;
    }

    private void saveDraft(Long conversationId, AiDraft draft) {
        tx.executeWithoutResult(status -> conversationRepository.updateDraft(conversationId, draft.isEmpty() ? null : toJson(draft)));
    }

    // 지난 대화를 사용자 -> AI 순서로 모은다. 마지막 답 뒤에 있었던 일(초안 적용 등)은 이번 질문 앞에 붙인다
    private String history(AiChatRun run, List<LlmRequest.Turn> turns) {
        List<AiChatMessage> messages = messageRepository.findByConversationIdAndIdGreaterThanEqualOrderById(run.conversationId, 0L);
        // 끝의 두 줄은 이번 질문과 지금 만드는 답이다
        messages = messages.subList(0, Math.max(0, messages.size() - 2));
        messages = messages.subList(Math.max(0, messages.size() - properties.historyMessages()), messages.size());

        StringBuilder events = new StringBuilder();
        for(AiChatMessage message : messages) {
            switch (message.getRole()) {
                case AiChatMessage.ROLE_EVENT -> events.append("[지난 일] ").append(message.getContent()).append("\n");
                case AiChatMessage.ROLE_USER -> {
                    turns.add(new LlmRequest.Turn(true, events + message.getContent()));
                    events.setLength(0);
                }
                default -> {
                    // 오래된 대화를 잘라 답부터 시작하면 그 답은 뺀다
                    if(!turns.isEmpty()) {
                        turns.add(new LlmRequest.Turn(false, answerText(message)));
                    }
                }
            }
        }
        return events.toString();
    }

    private String answerText(AiChatMessage message) {
        StringBuilder text = new StringBuilder(message.getContent() == null ? "" : message.getContent().strip());
        if(!AiChatMessage.DONE.equals(message.getStatus())) {
            text.append(text.isEmpty() ? "" : "\n\n").append("(답을 마치지 못했다: ").append(message.getErrorMessage()).append(")");
        }
        if(message.getScripts() != null) {
            for(AiSqlScript script : readJson(message.getScripts(), new TypeReference<List<AiSqlScript>>() { })) {
                text.append("\n\n[전달한 SQL 스크립트: ").append(script.title()).append(" / ").append(script.datasource()).append("]\n").append(script.sql());
            }
        }
        return text.isEmpty() ? "(내용 없음)" : text.toString();
    }

    private String contextOf(AiChatRun run, AiDraft draft) {
        Map<String, DslFile> saved = draftService.savedFiles(run.applicationId);
        String folder = DslFolder.VIEW_OBJECT.path() + "/" + run.objectCode + "/";
        StringBuilder out = new StringBuilder("<context>\n지금 열어 둔 화면: ").append(run.objectCode)
                .append("\n애플리케이션 ID: ").append(run.applicationId).append("\n");

        if(!draft.isEmpty()) {
            out.append("\n아직 적용하지 않은 초안 파일:\n");
            draft.getFiles().forEach((path, entry) -> out.append("- ").append(path).append(entry.content() == null ? " (삭제)" : "").append("\n"));
            List<String> conflicts = draftService.inspect(run.applicationId, draft).conflicts();
            if(!conflicts.isEmpty()) {
                out.append("\n초안을 쓴 뒤 저장된 내용이 바뀐 파일 (get_metadata 로 저장된 내용을 읽고 그 변경을 살려 초안을 다시 쓴다): ")
                        .append(String.join(", ", conflicts)).append("\n");
            }
        }

        out.append("\n지금 화면의 파일 (초안이 있으면 초안):\n");
        Set<String> paths = new TreeSet<>(saved.keySet());
        paths.addAll(draft.getFiles().keySet());
        for(String path : paths) {
            if(path.startsWith(folder)) {
                String content = AiDraftService.read(saved, draft, path).orElse(null);
                if(content == null) {
                    continue;
                }
                out.append("\n## ").append(path).append("\n");
                out.append(out.length() + content.length() > MAX_CONTEXT_LENGTH ? "(길어서 뺐다. read_files 로 읽는다)\n" : "```\n" + content.stripTrailing() + "\n```\n");
            }
        }
        String view = folder + "metadata.json";
        List<DslIssue> problems = AiDraftService.contentIssues(view, AiDraftService.read(saved, draft, view).orElse(null)).stream().filter(DslIssue::isError).toList();
        if(!problems.isEmpty()) {
            out.append("\n지금 화면의 구조 오류 (화면이 깨져 보이는 원인이다):\n");
            problems.forEach(issue -> out.append("- ").append(issue.message()).append("\n"));
        }
        return out.append("</context>\n\n").toString();
    }

    private void finish(AiChatRun run, String status, String content, List<AiSqlScript> scripts, String error, long inputTokens, long outputTokens) {
        try {
            tx.executeWithoutResult(t -> {
                messageRepository.finish(run.messageId, status, content, toJson(run.steps()),
                    scripts.isEmpty() ? null : toJson(scripts), AccessLogWriter.truncate(error, MAX_ERROR_LENGTH), inputTokens, outputTokens);
                conversationRepository.touch(run.conversationId, LocalDateTime.now());
            });
        }
        catch (RuntimeException e) {
            log.error("AI Chat 답을 저장하지 못했습니다. [{}]", run.messageId, e);
        }
    }

    // 1초마다: 다른 서버에서 누른 중지와 시간 제한을 확인하고 진행 상황을 저장한다
    private void tick() {
        try {
            if(runs.isEmpty()) {
                return;
            }
            List<AiChatRun> active = List.copyOf(runs.values());
            List<Long> canceled = messageRepository.findCancelRequested(active.stream().map(run -> run.messageId).toList());
            for(AiChatRun run : active) {
                if(canceled.contains(run.messageId)) {
                    run.stop(false);
                }
                else if(Instant.now().isAfter(run.deadline)) {
                    run.stop(true);
                }
                tx.executeWithoutResult(status -> messageRepository.updateProgress(run.messageId, run.text(), toJson(run.steps()), LocalDateTime.now()));
            }
        }
        catch (RuntimeException e) {
            log.warn("AI Chat 진행 상황을 저장하지 못했습니다: {}", e.toString());
        }
    }
}
