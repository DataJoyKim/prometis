package com.prometis.appbuilder.app.node.executor;

import com.prometis.appbuilder.app.dto.RequestMessage;
import com.prometis.appbuilder.app.node.NodeConfig;
import com.prometis.appbuilder.app.node.NodeExecutor;
import com.prometis.appbuilder.app.node.NodeResult;
import com.prometis.appbuilder.app.node.code.ResultType;
import com.prometis.appbuilder.app.query.QueryRequest;
import com.prometis.appbuilder.app.query.QueryResult;
import com.prometis.appbuilder.app.query.QueryService;
import com.prometis.appbuilder.app.query.code.QueryResultCode;
import com.prometis.appbuilder.security.domain.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class QueryExecutor implements NodeExecutor {
    private final QueryService queryService;
    private final NodeConfig config;

    /**
     * IN 메시지의 행마다 쿼리를 한 번씩 실행하고 결과를 이어 붙인다. 결과 행에는 몇 번째 IN 행의 결과인지 _seq 를 붙인다.
     * 한 행이라도 SQL 이 실패하면(QueryResultCode.FAILURE) 노드를 실패로 돌려준다. 나머지 행은 그대로 실행하고,
     * 실패한 행의 [{errorCode, message}] 도 결과에 남겨 에러응답(E-EXE-001/002)에서 무엇이 왜 실패했는지 보이게 한다.
     * 실패 이유는 처음 실패한 행의 것을 NodeResult.message 로 남긴다 (노드 실행 로그의 실패 메시지).
     */
    @Override
    public NodeResult execute(AuthenticatedUser user, String functionName, RequestMessage.Header header, List<Map<String, Object>> params) {
        ResultType resultType = ResultType.SUCCESS;
        String failureMessage = null;
        List<Map<String,Object>> results = new ArrayList<>();

        int rowNo = 0;
        for(Map<String, Object> param : params) {
            rowNo++;
            String seq = String.valueOf(param.get(config.getRequestMessageSeqKey()));

            QueryRequest queryParams = QueryRequest.builder()
                                        .contents(param)
                                        .build();

            QueryResult queryResults = queryService.execute(header.getApplicationId(), functionName, queryParams);
            List<Map<String, Object>> rows = queryResults.getResults() == null ? new ArrayList<>() : queryResults.getResults();

            if(QueryResultCode.FAILURE.equals(queryResults.getResultCode())) {
                resultType = ResultType.FAILURE;
                if(failureMessage == null) {
                    failureMessage = "SQL 실행에 실패했습니다. [" + rowNo + "번째 IN 행] " + reasonOf(queryResults, rows);
                }
            }

            for(Map<String,Object> result : rows) {
                result.put(config.getRequestMessageSeqKey(), seq);
            }

            results.addAll(rows);
        }

        return NodeResult.builder()
                .resultType(resultType)
                .results(results)
                .message(failureMessage)
                .build();
    }

    // 실패한 쿼리 결과의 이유: QueryService 가 담은 [{errorCode, message}] 의 message, 없으면 failedMessage
    private static String reasonOf(QueryResult result, List<Map<String, Object>> rows) {
        if(!rows.isEmpty() && rows.get(0) != null && rows.get(0).get("message") != null) {
            return String.valueOf(rows.get(0).get("message"));
        }
        if(result.getFailedMessage() != null) {
            return result.getFailedMessage();
        }
        return "";
    }
}
