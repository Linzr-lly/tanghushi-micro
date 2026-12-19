package com.tangnurse.ai.qa.persistence;

import java.time.LocalDateTime;

public record ConsultMessage(
        long id,
        long sessionId,
        int role,
        String content,
        String citeDocs,
        LocalDateTime createTime) {

    public static final int ROLE_USER = 1;
    public static final int ROLE_ASSISTANT = 2;
}
