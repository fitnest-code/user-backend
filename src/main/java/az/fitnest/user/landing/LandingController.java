package az.fitnest.user.landing;

import az.fitnest.user.client.StorageGrpcClient;
import az.fitnest.user.landing.LandingGoals.Goal;
import az.fitnest.user.model.entity.GoalReference;
import az.fitnest.user.model.entity.Translation;
import az.fitnest.user.repository.GoalReferenceRepository;
import az.fitnest.user.repository.TranslationRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/landing/v1/goals")
@RequiredArgsConstructor
@Tag(name = "Landing v1", description = "Goals of the BMI page. lang = az | en | ru.")
class LandingController {

    private static final CacheControl ONE_MINUTE =
            CacheControl.maxAge(Duration.ofMinutes(1)).cachePublic().staleWhileRevalidate(Duration.ofMinutes(1));
    private static final String IMAGE_PATH = "/landing/v1/goals/images/";

    private final LandingCache cache;
    private final GoalReferenceRepository goals;
    private final TranslationRepository translations;
    private final StorageGrpcClient storage;

    @GetMapping
    @Operation(summary = "Goals a visitor can pick")
    ResponseEntity<LandingGoals> goals(@RequestParam(defaultValue = "az") String lang) {
        return ResponseEntity.ok().cacheControl(ONE_MINUTE).body(goals(LandingLanguage.from(lang)));
    }

    @GetMapping("/images/{fileId:[1-9][0-9]{0,18}}")
    @Operation(summary = "Picture of a goal", description = "404 for every other file.")
    void image(@PathVariable String fileId, HttpServletResponse response) {
        LandingImageOutput output = new LandingImageOutput(response);
        String path = IMAGE_PATH + fileId;
        if (goals(LandingLanguage.AZ).items().stream().anyMatch(goal -> path.equals(goal.imageUrl()))) {
            storage.downloadFile(fileId, part -> {
                // The storage client reports a broken download as an empty part; stop, so half a picture is not cached.
                if (!part.hasFileData() && output.isStarted()) {
                    throw new IllegalStateException("error.rpc_failed");
                }
                try {
                    output.write(part.getFileData().toByteArray());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
        if (!output.isStarted()) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        }
    }

    private LandingGoals goals(LandingLanguage language) {
        return cache.get("goals-" + language, () -> load(language));
    }

    private LandingGoals load(LandingLanguage language) {
        Map<String, String> translated = new HashMap<>();
        for (Translation row : translations.findByEntityType("GoalReference")) {
            if (language.name().equalsIgnoreCase(row.getLanguageCode())) {
                translated.put(row.getEntityId() + '|' + row.getFieldName(), row.getFieldValue());
            }
        }
        return new LandingGoals(goals.findAllByOrderByGoalCodeAsc().stream().map(goal -> new Goal(
                goal.getGoalCode(),
                text(translated, goal, "title", goal.getTitle()),
                text(translated, goal, "subtitle", goal.getSubtitle()),
                imageUrl(goal.getImageUrl()))).toList());
    }

    private static String text(Map<String, String> translated, GoalReference goal, String field, String azerbaijani) {
        String value = translated.get(goal.getGoalCode() + '|' + field);
        return value == null || value.isBlank() ? azerbaijani : value;
    }

    private static String imageUrl(String stored) {
        String fileId = stored == null ? "" : stored.substring(stored.lastIndexOf('/') + 1);
        return fileId.matches("[1-9][0-9]{0,18}") ? IMAGE_PATH + fileId : null;
    }
}
