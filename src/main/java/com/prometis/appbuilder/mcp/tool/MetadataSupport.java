package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.prometis.appbuilder.console.app.deploy.dsl.DslJson;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFile;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFolder;

import java.util.*;

/**
 * DslExporter 결과를 메타데이터(종류 + ID) 단위로 묶는다.
 */
final class MetadataSupport {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final List<String> NAME_FIELDS = List.of("displayName", "objectName", "menuNm", "jobName", "name", "layoutTitle");

    private MetadataSupport() {
    }

    record Key(DslFolder folder, String id) {
    }

    static final String HIDDEN = "(MCP 에서는 보여주지 않음)";
    // 접속 정보. 데이터소스는 이름으로만 참조하므로 DSL 을 만드는 데 필요 없다
    private static final Map<DslFolder, List<String>> CONNECTION_FIELDS = Map.of(
            DslFolder.DATABASE, List.of("url", "username"),
            DslFolder.REST_SERVER, List.of("baseUrl"),
            DslFolder.NOTIFICATION_PROVIDER, List.of("options"));

    /**
     * 데이터소스 문서의 접속 정보(주소, 계정, 옵션)를 가린다. 비밀번호/시크릿은 DslExporter 가 이미 빼고 내보낸다.
     */
    static String maskConnection(DslFile file) {
        List<String> fields = CONNECTION_FIELDS.get(file.folder());
        if(fields == null || !file.path().endsWith(DslFolder.FILE_EXTENSION)) {
            return file.content();
        }
        try {
            JsonNode node = MAPPER.readTree(file.content());
            if(!(node instanceof ObjectNode object)) {
                return file.content();
            }
            for(String field : fields) {
                if(object.has(field) && !object.get(field).isNull()) {
                    object.put(field, HIDDEN);
                }
            }
            return DslJson.write(object);
        }
        catch (Exception e) {
            return "{}";
        }
    }

    static Map<Key, List<DslFile>> group(List<DslFile> files) {
        Map<Key, List<DslFile>> groups = new TreeMap<>(Comparator.comparing((Key key) -> key.folder().ordinal()).thenComparing(Key::id));
        for(DslFile file : files) {
            groups.computeIfAbsent(new Key(file.folder(), file.id()), k -> new ArrayList<>()).add(file);
        }
        groups.values().forEach(list -> list.sort(Comparator.comparing(DslFile::path)));
        return groups;
    }

    static Optional<DslFolder> folderOf(String kind) {
        if(kind == null || kind.isBlank()) {
            return Optional.empty();
        }
        String value = kind.trim();
        return Arrays.stream(DslFolder.values())
                .filter(folder -> folder.kind().equalsIgnoreCase(value) || folder.name().equalsIgnoreCase(value) || folder.path().equalsIgnoreCase(value))
                .findFirst();
    }

    static String kinds() {
        return String.join(", ", Arrays.stream(DslFolder.values()).map(DslFolder::kind).toList());
    }

    // metadata 의 표시 이름. 없으면 null
    static String nameOf(List<DslFile> files) {
        for(DslFile file : files) {
            if(!file.path().endsWith(".json") || file.path().contains("/" + DslFolder.ACTIONS_DIRECTORY + "/")) {
                continue;
            }
            try {
                JsonNode node = MAPPER.readTree(file.content());
                for(String field : NAME_FIELDS) {
                    if(node.hasNonNull(field) && !node.get(field).asText().isBlank()) {
                        return node.get(field).asText();
                    }
                }
            }
            catch (Exception ignored) {
                // 이름만 못 보여줄 뿐이다
            }
        }
        return null;
    }
}
