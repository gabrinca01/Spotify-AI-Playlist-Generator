package com.gabriele.spotifyai.application.port.in;

import com.gabriele.spotifyai.application.dto.query.GetUserHistoryQuery;
import com.gabriele.spotifyai.application.dto.result.GenerationHistoryResult;

import java.util.List;

/**
 * Inbound port for retrieving a user's playlist generation history.
 */
public interface GetUserHistoryUseCase {

    /**
     * Retrieves paginated generation history for a user.
     *
     * @param query the history query with pagination
     * @return list of history entries
     */
    List<GenerationHistoryResult> getHistory(GetUserHistoryQuery query);
}
