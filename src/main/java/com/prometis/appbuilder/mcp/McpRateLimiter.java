package com.prometis.appbuilder.mcp;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 토큰마다 최근 1분 동안의 호출 수를 센다 (서버 한 대 기준, 메모리). 넘으면 거절한다.
 * 전역에서 유일한 값(스케줄러 작업코드 등)이 쓰이는지 반복 조회로 알아내는 것도 이 한도로 늦춘다.
 */
@Component
public class McpRateLimiter {
    private static final long WINDOW_MILLIS = 60_000L;

    private final Map<Long, Deque<Long>> calls = new ConcurrentHashMap<>();

    public boolean tryAcquire(Long tokenId, int limitPerMinute) {
        return tryAcquire(tokenId, limitPerMinute, System.currentTimeMillis());
    }

    boolean tryAcquire(Long tokenId, int limitPerMinute, long now) {
        Deque<Long> window = calls.computeIfAbsent(tokenId, id -> new ArrayDeque<>());
        synchronized (window) {
            while(!window.isEmpty() && window.peekFirst() <= now - WINDOW_MILLIS) {
                window.pollFirst();
            }
            if(window.size() >= limitPerMinute) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }
}
