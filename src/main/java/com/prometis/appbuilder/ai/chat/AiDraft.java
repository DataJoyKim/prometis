package com.prometis.appbuilder.ai.chat;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFile;

import java.util.Map;
import java.util.TreeMap;

/**
 * 아직 적용하지 않은 변경. 애플리케이션 폴더 아래 DSL 경로 -> 바뀐 내용.
 */
public class AiDraft {
    /**
     * @param content 새 내용. 지우는 파일이면 null
     * @param baseSha 이 초안을 쓸 때 저장돼 있던 내용의 SHA. 없던 파일이면 null. 적용할 때 그 사이 다른 사람이 바꿨는지 본다
     */
    public record Entry(String content, String baseSha) {
    }

    private Map<String, Entry> files = new TreeMap<>();

    public Map<String, Entry> getFiles() {
        return files;
    }

    public void setFiles(Map<String, Entry> files) {
        this.files = new TreeMap<>(files);
    }

    @JsonIgnore
    public boolean isEmpty() {
        return files.isEmpty();
    }

    /** 사용자가 본 초안과 적용하는 초안이 같은지 비교하는 값 */
    public String version() {
        StringBuilder text = new StringBuilder();
        files.forEach((path, entry) -> text.append(path).append('\0').append(entry.content()).append('\0').append(entry.baseSha()).append('\0'));
        return DslFile.gitBlobSha(text.toString());
    }
}
