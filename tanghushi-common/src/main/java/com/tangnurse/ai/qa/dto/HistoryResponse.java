package com.tangnurse.ai.qa.dto;

import com.tangnurse.ai.qa.model.CiteItem;

import java.util.List;

public record HistoryResponse(long sessionId, long total, int page, int size, List<MessageItem> records) {

    public HistoryResponse {
        records = records == null ? List.of() : List.copyOf(records);
    }

    public record MessageItem(
            long messageId,
            int role,
            String content,
            List<Long> citeDocs,
            List<CiteItem> citeList,
            String createTime) {

        public MessageItem {
            citeDocs = citeDocs == null ? List.of() : List.copyOf(citeDocs);
            citeList = citeList == null ? List.of() : List.copyOf(citeList);
        }
    }
}
