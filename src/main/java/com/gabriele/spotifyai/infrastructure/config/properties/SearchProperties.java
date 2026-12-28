package com.gabriele.spotifyai.infrastructure.config.properties;

import com.gabriele.spotifyai.application.search.SearchExecutionSettings;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Catalog search bounds for playlist generation.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "app.search")
public class SearchProperties {

    private int maxMandatorySearches = 8;
    private int maxOptionalSearches = 2;
    private int maxTotalSearches = 10;
    private int maxUniqueCandidates = 40;

    public SearchExecutionSettings toSettings() {
        return new SearchExecutionSettings(
                maxMandatorySearches,
                maxOptionalSearches,
                maxTotalSearches,
                maxUniqueCandidates);
    }
}
