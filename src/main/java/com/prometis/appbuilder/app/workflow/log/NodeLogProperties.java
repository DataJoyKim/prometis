package com.prometis.appbuilder.app.workflow.log;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * application.yml 의 platform.log.node 설정 (노드 실행 로그). 보관 기간/정리 주기는 다른 로그와 같은 platform.log 값을 쓴다.
 *
 * @param enabled             노드 실행 로그를 남길지. 비우면 남긴다
 * @param maxDataLength       요청 파라미터/응답 JSON 한 칸에 남길 최대 글자 수. 넘으면 앞부분만 남기고 잘렸다고 표시한다
 * @param maxNodesPerExecution 워크플로우 실행 한 번에 남길 최대 노드 수. 넘는 노드(큰 반복 등)는 남기지 않고 개수만 센다
 */
@ConfigurationProperties(prefix = "platform.log.node")
public record NodeLogProperties(Boolean enabled, Integer maxDataLength, Integer maxNodesPerExecution) {
    public static final int DEFAULT_MAX_DATA_LENGTH = 100_000;
    public static final int DEFAULT_MAX_NODES_PER_EXECUTION = 500;

    public NodeLogProperties {
        if(enabled == null) {
            enabled = true;
        }
        if(maxDataLength == null || maxDataLength < 1) {
            maxDataLength = DEFAULT_MAX_DATA_LENGTH;
        }
        if(maxNodesPerExecution == null || maxNodesPerExecution < 1) {
            maxNodesPerExecution = DEFAULT_MAX_NODES_PER_EXECUTION;
        }
    }

    public static NodeLogProperties defaults() {
        return new NodeLogProperties(null, null, null);
    }
}
