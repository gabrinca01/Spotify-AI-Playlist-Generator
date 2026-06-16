package com.gabriele.spotifyai.infrastructure.web.mapper;

import com.gabriele.spotifyai.application.dto.result.GenerationHistoryResult;
import com.gabriele.spotifyai.application.dto.result.PlaylistGenerationResult;
import com.gabriele.spotifyai.application.dto.result.TrackSummary;
import com.gabriele.spotifyai.infrastructure.web.dto.response.HistoryEntryResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.PlaylistResponse;
import com.gabriele.spotifyai.infrastructure.web.dto.response.TrackResponse;
import org.mapstruct.Mapper;

import java.util.List;

/**
 * MapStruct mapper between application results and API response DTOs.
 */
@Mapper(componentModel = "spring")
public interface WebDtoMapper {

    PlaylistResponse toResponse(PlaylistGenerationResult result);

    TrackResponse toTrackResponse(TrackSummary summary);

    List<TrackResponse> toTrackResponses(List<TrackSummary> summaries);

    HistoryEntryResponse toHistoryResponse(GenerationHistoryResult result);

    List<HistoryEntryResponse> toHistoryResponses(List<GenerationHistoryResult> results);
}
