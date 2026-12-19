package com.tangnurse.ai.qa.persistence;

import java.time.LocalDateTime;

public record ConsultSession(
        long id,
        long userId,
        String sessionTitle,
        String lastQuestion,
        int status,
        LocalDateTime createTime,
        LocalDateTime updateTime) {

    public static final int STATUS_ACTIVE = 1;
    public static final int STATUS_CLOSED = 2;

    public static ConsultSession newSession(long id, long userId, String question, LocalDateTime now) {
        String title = question.length() <= 30 ? question : question.substring(0, 30);
        String lastQuestion = question.length() <= 512 ? question : question.substring(0, 512);
        return new ConsultSession(id, userId, title, lastQuestion, STATUS_ACTIVE, now, now);
    }
}
