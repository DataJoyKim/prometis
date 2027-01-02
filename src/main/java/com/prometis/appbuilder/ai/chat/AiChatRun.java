package com.prometis.appbuilder.ai.chat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 이 서버가 처리 중인 질문 하나. 모델을 부르는 스레드와, 진행 상황을 저장하고 중지를 확인하는 스레드가 같이 쓴다.
 */
class AiChatRun {
    static class StoppedException extends RuntimeException {
        private final boolean timeout;

        StoppedException(boolean timeout) {
            super(null, null, false, false);
            this.timeout = timeout;
        }

        boolean timeout() {
            return timeout;
        }
    }

    final Long messageId;
    final Long conversationId;
    final String applicationId;
    final String objectCode;
    final Long userId;
    final Instant deadline;

    private final StringBuilder text = new StringBuilder();
    private final List<AiStep> steps = new ArrayList<>();
    private boolean stopped;
    private boolean timeout;
    private Thread waiting;

    AiChatRun(Long messageId, Long conversationId, String applicationId, String objectCode, Long userId, Instant deadline) {
        this.messageId = messageId;
        this.conversationId = conversationId;
        this.applicationId = applicationId;
        this.objectCode = objectCode;
        this.userId = userId;
        this.deadline = deadline;
    }

    synchronized void setText(String value) {
        text.setLength(0);
        text.append(value);
    }

    synchronized void appendText(String part) {
        text.append(part);
    }

    synchronized String text() {
        return text.toString();
    }

    synchronized void startStep(AiStep step) {
        steps.add(step);
    }

    synchronized void finishStep(AiStep step) {
        steps.set(steps.size() - 1, step);
    }

    synchronized List<AiStep> steps() {
        return List.copyOf(steps);
    }

    synchronized void stop(boolean timeout) {
        if(!stopped) {
            stopped = true;
            this.timeout = timeout;
        }
        // 모델의 응답을 기다릴 때만 깨운다. DB 작업 중에 인터럽트하면 연결이 망가질 수 있다
        if(waiting != null) {
            waiting.interrupt();
        }
    }

    synchronized void check() {
        if(stopped) {
            throw new StoppedException(timeout);
        }
    }

    synchronized void beginWait() {
        check();
        waiting = Thread.currentThread();
    }

    synchronized void endWait() {
        waiting = null;
        Thread.interrupted();
    }
}
