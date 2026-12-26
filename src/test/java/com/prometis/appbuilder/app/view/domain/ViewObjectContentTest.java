package com.prometis.appbuilder.app.view.domain;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 화면빌더 상단바에 보여주는 마지막 수정 시각이 처음 저장할 때와 다시 저장할 때 채워지는지 확인한다.
 */
class ViewObjectContentTest {
    @Test
    void 처음_저장하면_수정_시각이_채워진다() {
        ViewObjectContent content = ViewObjectContent.builder().applicationId("ehr").objectCode("V1").content("[]").build();

        content.onCreate();

        assertNotNull(content.getUpdatedAt());
    }

    @Test
    void 내용이_같아도_다시_저장하면_수정_시각이_바뀐다() {
        LocalDateTime before = LocalDateTime.of(2020, 1, 1, 0, 0);
        ViewObjectContent content = ViewObjectContent.builder().applicationId("ehr").objectCode("V1").content("[]").updatedAt(before).build();

        content.update("[]");

        assertTrue(content.getUpdatedAt().isAfter(before));
    }
}
