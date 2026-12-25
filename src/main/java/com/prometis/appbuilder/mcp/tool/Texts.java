package com.prometis.appbuilder.mcp.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * 도구 결과 글을 만드는 도우미. 결과가 모델 컨텍스트를 채우지 않게 길이를 자른다.
 */
public final class Texts {
    private static final ObjectMapper MAPPER = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private Texts() {
    }

    public static String json(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        }
        catch (Exception e) {
            return String.valueOf(value);
        }
    }

    public static String cut(String text, int max) {
        if(text == null) {
            return "";
        }
        if(text.length() <= max) {
            return text;
        }
        return text.substring(0, max) + " …(" + (text.length() - max) + "자 생략)";
    }
}
