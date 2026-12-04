package com.versestudio.poems.application;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Poem settings under {@code verse.poems}.
 *
 * @param autoVersionInterval an edit saves an automatic version of the previous
 *                            text when the newest version is older than this
 */
@ConfigurationProperties("verse.poems")
public record PoemProperties(@DefaultValue("10m") Duration autoVersionInterval) {
}
