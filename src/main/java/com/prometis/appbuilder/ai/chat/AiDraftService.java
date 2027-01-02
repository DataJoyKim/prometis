package com.prometis.appbuilder.ai.chat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.ai.AiException;
import com.prometis.appbuilder.console.app.deploy.DslPostActionRunner;
import com.prometis.appbuilder.console.app.deploy.dsl.*;
import com.prometis.appbuilder.console.app.deploy.dto.DeployImportChange;
import com.prometis.appbuilder.mcp.tool.DslCheckService;
import com.prometis.appbuilder.mcp.tool.McpToolException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * AI 가 만든 초안(DSL 파일)을 고치고, 검사하고, 적용한다. 검사와 반영은 콘솔 Deploy 와 같은 코드(DslValidator, DslImporter)로 한다.
 */
@Service
@RequiredArgsConstructor
public class AiDraftService {
    /** AI 가 고칠 수 있는 종류. 데이터소스, 사이트, 외부 공개(REST API), 스케줄러는 콘솔에서만 바꾼다 */
    static final Set<DslFolder> WRITABLE = EnumSet.of(DslFolder.VIEW_OBJECT, DslFolder.MENU, DslFolder.COMMON_CODE,
            DslFolder.WORKFLOW, DslFolder.QUERY, DslFolder.ENTITY, DslFolder.REST_CLIENT, DslFolder.NOTIFICATION,
            DslFolder.MESSAGE_PROCESSOR, DslFolder.CODE);
    private static final int MAX_FILE_LENGTH = 500_000;
    private static final int MAX_FILES = 200;

    private final DslExporter dslExporter;
    private final DslValidator dslValidator;
    private final DslImporter dslImporter;
    private final DslCheckService checkService;
    private final DslPostActionRunner postActionRunner;
    private final ObjectMapper objectMapper;

    /**
     * @param issues    초안 때문에 새로 생기는 문제. 원래 있던 문제는 뺀다
     * @param conflicts 초안을 쓴 뒤 저장된 내용이 바뀐 파일
     */
    public record Inspection(String version, List<DeployImportChange> changes, List<DslIssue> issues, List<String> conflicts,
                             DslImportPlanner.Plan plan) {
        public List<DslIssue> errors() {
            return issues.stream().filter(DslIssue::isError).toList();
        }
    }

    public record Applied(int created, int updated, List<String> changed, List<String> warnings) {
    }

    /** DB 에는 썼고, 커밋한 뒤에 finish 로 나머지를 마쳐야 한다 */
    public record Written(DslImporter.Outcome outcome, List<String> changed) {
    }

    /** 지금 저장된 DSL. 애플리케이션 폴더 아래 경로 -> 파일 */
    public Map<String, DslFile> savedFiles(String applicationId) {
        Map<String, DslFile> files = new TreeMap<>();
        for(DslFile file : dslExporter.export(applicationId)) {
            files.put(file.path().substring(applicationId.length() + 1), file);
        }
        return files;
    }

    /** 초안을 덮은 내용. 없거나 초안에서 지운 파일이면 empty */
    public static Optional<String> read(Map<String, DslFile> saved, AiDraft draft, String path) {
        AiDraft.Entry entry = draft.getFiles().get(path);
        if(entry != null) {
            return Optional.ofNullable(entry.content());
        }
        return Optional.ofNullable(saved.get(path)).map(DslFile::content);
    }

    public void write(String applicationId, Map<String, DslFile> saved, AiDraft draft, String path, String content) {
        requireWritable(applicationId, path);
        if(content.length() > MAX_FILE_LENGTH) {
            throw new McpToolException("'" + path + "' 가 너무 큽니다 (최대 " + MAX_FILE_LENGTH + "자).");
        }
        if(path.endsWith(DslFolder.FILE_EXTENSION)) {
            try {
                if(!DslJson.read(content).isObject()) {
                    throw new McpToolException("'" + path + "' 의 내용은 JSON 객체여야 합니다.");
                }
            }
            catch (JsonProcessingException e) {
                throw new McpToolException("'" + path + "' 의 JSON 형식이 틀렸습니다: " + e.getOriginalMessage()
                        + (e.getLocation() == null ? "" : " (" + e.getLocation().getLineNr() + "번째 줄)"));
            }
        }
        if(!draft.getFiles().containsKey(path) && draft.getFiles().size() >= MAX_FILES) {
            throw new McpToolException("초안에는 파일을 " + MAX_FILES + "개까지 둘 수 있습니다. 사용자에게 먼저 적용하도록 안내하세요.");
        }
        put(saved, draft, path, content);
    }

    // 저장된 메타데이터를 통째로 지우는 것은 사람이 콘솔에서 한다. 초안에서 만든 파일과 화면 액션만 지울 수 있다
    public void delete(String applicationId, Map<String, DslFile> saved, AiDraft draft, String path) {
        DslFolder.Location location = requireWritable(applicationId, path);
        if(read(saved, draft, path).isEmpty()) {
            throw new McpToolException("'" + path + "' 가 없습니다.");
        }
        if(!saved.containsKey(path)) {
            draft.getFiles().remove(path);
            return;
        }
        if(location.part() != DslFolder.Part.ACTION && location.part() != DslFolder.Part.ACTION_SCRIPT) {
            throw new McpToolException("저장된 " + location.folder().kind() + " '" + location.id() + "' 는 지울 수 없습니다. 지워야 하면 사용자에게 콘솔에서 직접 지우도록 안내하세요.");
        }
        put(saved, draft, path, null);
    }

    private static void put(Map<String, DslFile> saved, AiDraft draft, String path, String content) {
        DslFile file = saved.get(path);
        draft.getFiles().put(path, new AiDraft.Entry(content, file == null ? null : file.gitBlobSha()));
    }

    /** 앞에 애플리케이션 폴더를 붙인 경로와 안 붙인 경로를 모두 받는다 */
    public static String normalize(String applicationId, String path) {
        String value = path == null ? "" : path.trim().replace('\\', '/').replaceFirst("^(\\./|/)+", "");
        boolean relative = DslFolder.locate(applicationId, applicationId + "/" + value).isPresent();
        return !relative && value.startsWith(applicationId + "/") ? value.substring(applicationId.length() + 1) : value;
    }

    private static DslFolder.Location requireWritable(String applicationId, String path) {
        DslFolder.Location location = path.contains("..") ? null : DslFolder.locate(applicationId, applicationId + "/" + path).orElse(null);
        if(location == null) {
            throw new McpToolException("'" + path + "' 는 DSL 파일 위치가 아닙니다. 예: workflow/workflow/EMP_LIST.json, view/view-object/EMP_VIEW/metadata.json");
        }
        if(!WRITABLE.contains(location.folder())) {
            throw new McpToolException(location.folder().kind() + " 는 여기서 바꿀 수 없습니다. 필요하면 사용자에게 콘솔에서 설정하도록 안내하세요.");
        }
        return location;
    }

    /** DslCheckService 를 쓰는 도구(시뮬레이션, 미리보기)에 넘길 files / deletedPaths */
    public ObjectNode arguments(String applicationId, AiDraft draft) {
        ObjectNode arguments = objectMapper.createObjectNode();
        ObjectNode files = arguments.putObject("files");
        ArrayNode deletedPaths = arguments.putArray("deletedPaths");
        draft.getFiles().forEach((path, entry) -> {
            if(entry.content() == null) {
                deletedPaths.add(applicationId + "/" + path);
            }
            else {
                files.put(applicationId + "/" + path, entry.content());
            }
        });
        return arguments;
    }

    @Transactional(readOnly = true)
    public Inspection inspect(String applicationId, AiDraft draft) {
        if(draft.isEmpty()) {
            return new Inspection(draft.version(), List.of(), List.of(), List.of(), new DslImportPlanner.Plan(List.of(), List.of()));
        }
        DslCheckService.Overlay overlay = checkService.overlay(applicationId, arguments(applicationId, draft), false);
        DslImportPlanner.Plan plan = DslImportPlanner.plan(applicationId, overlay.localFiles(), overlay.resultContents(), true);

        Map<String, String> savedContents = new LinkedHashMap<>();
        overlay.localFiles().forEach((path, file) -> savedContents.put(path, file.content()));
        // 원래 있던 문제는 빼지만, 초안이 고쳐 쓰는 화면의 구조 오류는 그대로 두면 계속 깨져 보이므로 남긴다
        Set<DslIssue> before = new HashSet<>(validate(applicationId, savedContents));

        List<DslIssue> issues = new ArrayList<>(validate(applicationId, overlay.resultContents()));
        issues.removeIf(issue -> before.contains(issue) && !(issue.isError() && ViewContentRule.isContentIssue(issue)
                && draft.getFiles().containsKey(issue.path().substring(applicationId.length() + 1))));
        issues.addAll(dslImporter.check(applicationId, plan.changes()));
        issues.sort(Comparator.comparing(issue -> issue.isError() ? 0 : 1));

        Set<String> changedPaths = new HashSet<>();
        plan.previewChanges().forEach(change -> change.files().forEach(file -> changedPaths.add(file.path())));
        List<String> conflicts = draft.getFiles().entrySet().stream()
                .filter(entry -> changedPaths.contains(entry.getKey()))
                .filter(entry -> !Objects.equals(entry.getValue().baseSha(),
                        Optional.ofNullable(overlay.localFiles().get(entry.getKey())).map(DslFile::gitBlobSha).orElse(null)))
                .map(Map.Entry::getKey).toList();
        return new Inspection(draft.version(), plan.previewChanges(), issues, conflicts, plan);
    }

    /** 화면이나 액션 파일 하나의 구조와 옵션 문제. 둘 다 아니면 비어 있다 */
    public static List<DslIssue> contentIssues(String path, String content) {
        String folder = DslFolder.VIEW_OBJECT.path() + "/[^/]+/";
        boolean action = path.matches(folder + DslFolder.ACTIONS_DIRECTORY + "/[^/]+/metadata\\.json");
        if(content == null || !(action || path.matches(folder + "metadata\\.json"))) {
            return List.of();
        }
        try {
            JsonNode node = DslJson.read(content);
            return action ? ViewContentRule.checkAction(path, node) : ViewContentRule.checkView(path, node);
        }
        catch (JsonProcessingException e) {
            return List.of();
        }
    }

    private List<DslIssue> validate(String applicationId, Map<String, String> contents) {
        Map<String, String> files = new LinkedHashMap<>();
        contents.forEach((path, content) -> files.put(applicationId + "/" + path, content));
        return dslValidator.validate(applicationId, files);
    }

    /**
     * @param version 사용자가 확인한 초안 (Inspection.version)
     * @param force   초안을 쓴 뒤 저장된 내용이 바뀌었어도 덮어쓴다
     */
    public Written apply(String applicationId, AiDraft draft, String version, boolean force) {
        Inspection inspection = inspect(applicationId, draft);
        if(!inspection.version().equals(version)) {
            throw AiException.conflict("확인한 뒤에 초안이 바뀌었습니다. 변경 내용을 다시 확인해주세요.");
        }
        if(inspection.changes().isEmpty()) {
            throw AiException.badRequest("적용할 변경이 없습니다.");
        }
        if(!inspection.conflicts().isEmpty() && !force) {
            throw AiException.conflict("초안을 만든 뒤에 저장된 내용이 바뀌었습니다: " + String.join(", ", inspection.conflicts()));
        }
        List<DslIssue> errors = inspection.errors();
        if(!errors.isEmpty()) {
            throw AiException.badRequest("초안에 오류가 " + errors.size() + "건 있어 적용할 수 없습니다. AI 에게 고쳐 달라고 해주세요.\n- " + errors.get(0).message());
        }
        if(inspection.plan().changes().stream().anyMatch(change -> change.action() == DslImporter.Action.DELETE)) {
            throw AiException.badRequest("저장된 메타데이터를 지우는 초안은 적용할 수 없습니다.");
        }

        DslImporter.Outcome outcome = dslImporter.apply(applicationId, inspection.plan().changes());
        return new Written(outcome, inspection.changes().stream().map(change -> change.kind() + " " + change.id()).toList());
    }

    /** 반영을 커밋한 뒤에 부른다 (HTML 소스 등 DB 밖의 일) */
    public Applied finish(String applicationId, Written written) {
        DslImporter.Outcome outcome = written.outcome();
        List<String> warnings = new ArrayList<>(outcome.postActions().warnings());
        postActionRunner.run(applicationId, outcome.postActions(), warnings);
        return new Applied(outcome.created(), outcome.updated(), written.changed(), warnings);
    }
}
