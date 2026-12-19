package com.tangnurse.ai.qa.context;

import java.util.List;

public interface SessionContextStore {

    List<Turn> load(long sessionId, int maxTurns);

    void append(long sessionId, String question, String answer);
}
