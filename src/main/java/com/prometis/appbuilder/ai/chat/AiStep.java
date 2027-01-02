package com.prometis.appbuilder.ai.chat;

/**
 * @param result RUNNING / DONE / ERROR
 */
public record AiStep(String name, String label, String detail, String result) {
}
