package com.analytics.sps.config;

import com.analytics.sps.service.FeatureBuilderService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Refuses to start the app if the Java feature order doesn't match the one
 * the model was trained with.
 *
 * If the two drift apart nothing crashes - the model just gets attendance
 * where it expects marks and hands back confident nonsense. That's bad
 * enough that we'd rather not start at all.
 *
 * The file is only readable when the ML service lives next to the backend
 * (the normal local setup). If it can't be found we log a warning and carry
 * on, since the ML service may well be deployed somewhere else.
 */
@Component
public class FeatureContractCheck {

    private static final Logger log = LoggerFactory.getLogger(FeatureContractCheck.class);

    private final Path featureNamesFile;
    private final ObjectMapper objectMapper;

    public FeatureContractCheck(@Value("${ml.feature-names-file}") String featureNamesFile, ObjectMapper objectMapper) {
        this.featureNamesFile = Path.of(featureNamesFile).toAbsolutePath().normalize();
        this.objectMapper = objectMapper;
    }

    // Runs while the context is being built, i.e. before the web server
    // accepts a single request.
    @PostConstruct
    public void verify() throws IOException {
        if (!Files.exists(featureNamesFile)) {
            log.warn("Can't find {} - skipping the feature order check. "
                    + "Set ml.feature-names-file if the ML service lives elsewhere.", featureNamesFile);
            return;
        }

        List<String> trainedWith = objectMapper.readValue(featureNamesFile.toFile(), new TypeReference<>() {});
        if (!trainedWith.equals(FeatureBuilderService.FEATURE_ORDER)) {
            throw new IllegalStateException(String.format(
                    "Feature order mismatch!%n  model (%s): %s%n  backend (FeatureBuilderService): %s%n"
                            + "Fix one side and retrain, or predictions will be garbage.",
                    featureNamesFile, trainedWith, FeatureBuilderService.FEATURE_ORDER));
        }
        log.info("Feature order matches {}", featureNamesFile);
    }
}
