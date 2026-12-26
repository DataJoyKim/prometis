package com.prometis.appbuilder.console.app.deploy;

import com.prometis.appbuilder.console.app.deploy.dsl.DslFile;
import com.prometis.appbuilder.console.app.deploy.dsl.DslFolder;
import com.prometis.appbuilder.console.app.deploy.dsl.DslImportPlanner;
import com.prometis.appbuilder.console.app.deploy.dsl.DslJson;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class DslJsonTest {
    private static final String PATH = "workflow/workflow/W001.json";

    @Test
    void JSON은_표기가_달라도_값이_같으면_같다() {
        String written = DslJson.write(Map.of("ipGroups", List.of()));
        assertTrue(written.contains("[ ]"));

        assertTrue(DslJson.sameContent(PATH, "{\"ipGroups\": []}", written));
        assertTrue(DslJson.sameContent(PATH, "{\r\n  \"a\": 1,\r\n  \"b\": {}\r\n}", "{\"b\":{ },\"a\":1}"));
    }

    @Test
    void 값이_다르면_다르다() {
        assertFalse(DslJson.sameContent(PATH, "{\"domains\": []}", "{\"domains\": [\"a.com\"]}"));
        assertFalse(DslJson.sameContent(PATH, "{\"domains\": []}", "{\"domains\": null}"));
        assertFalse(DslJson.sameContent(PATH, "{\"domains\": []}", "{}"));
        assertFalse(DslJson.sameContent(PATH, "{\"nodes\": [1, 2]}", "{\"nodes\": [2, 1]}"));
        assertFalse(DslJson.sameContent(PATH, "{\"note\": \"a b\"}", "{\"note\": \"a  b\"}"));
        assertFalse(DslJson.sameContent(PATH, "{깨진 JSON", "{ 깨진 JSON"));
        assertFalse(DslJson.sameContent(PATH, null, "{}"));
    }

    @Test
    void JSON이_아닌_파일은_글자_그대로_비교한다() {
        assertFalse(DslJson.sameContent("workflow/query/Q001/query.sql", "[]", "[ ]"));
        assertTrue(DslJson.sameContent("workflow/query/Q001/query.sql", "select 1", "select 1"));
    }

    @Test
    void 배포_비교는_빈_배열_표기만_다른_워크플로우를_수정으로_잡지_않는다() {
        String content = DslJson.write(Map.of("workflowCode", "W001", "ipGroups", List.of(), "domains", List.of()));
        Map<String, DslFile> local = new TreeMap<>(Map.of(PATH, new DslFile("ehr/" + PATH, DslFolder.WORKFLOW, "W001", content)));

        assertTrue(DslImportPlanner.plan("ehr", local, new TreeMap<>(Map.of(PATH, content.replace("[ ]", "[]"))), true).changes().isEmpty());
        assertEquals(1, DslImportPlanner.plan("ehr", local, new TreeMap<>(Map.of(PATH, content.replaceFirst("\\[ ]", "[\"X\"]"))), true).changes().size());
    }
}
