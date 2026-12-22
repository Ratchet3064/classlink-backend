package me.asell.classlink.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.errors.AnthropicException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaMessage;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlock;
import com.anthropic.models.beta.messages.MessageCreateParams;
import java.time.Duration;
import java.util.Optional;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The only class that talks to Claude (Anthropic's official Java SDK).
 *
 * One request per text: the instructions go in the system prompt, the facts (JSON) in the user
 * message. Server-side fallbacks are on (Opus and Sonnet models): if the model declines a request,
 * Anthropic retries it on a fallback model instead of failing. Logs never contain the facts or the text, only token counts.
 */
public class ClaudeAiWriter implements AiWriter {

    private static final Logger log = LoggerFactory.getLogger(ClaudeAiWriter.class);

    private final AnthropicClient client;
    private final String model;
    private final boolean withFallbacks;

    /** {@code model} comes from APP_AI_MODEL, e.g. claude-sonnet-5-5 (the default) or claude-opus-5-5. */
    public ClaudeAiWriter(String apiKey, String model) {
        this.client = AnthropicOkHttpClient.builder()
                .apiKey(apiKey)
                .timeout(Duration.ofSeconds(100)) // nginx waits 120 s for /api
                .maxRetries(1)
                .build();
        this.model = model;
        // Server-side fallbacks exist for the Opus and Sonnet models, not for Haiku.
        this.withFallbacks = !model.contains("haiku");
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public String write(AiDraftType type, String instructions, String input) {
        boolean paper = type == AiDraftType.PAPER;
        MessageCreateParams.Builder builder = MessageCreateParams.builder()
                .model(model)
                // The limit covers the model's thinking too, so it is well above the text's length.
                .maxTokens(paper ? 16000L : 4000L)
                // Short texts need little thinking; a whole paper gets more.
                .outputConfig(BetaOutputConfig.builder()
                        .effort(paper ? BetaOutputConfig.Effort.MEDIUM : BetaOutputConfig.Effort.LOW)
                        .build())
                .system(instructions)
                .addUserMessage(input);
        if (withFallbacks) {
            builder.fallbacksDefault().addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01);
        }
        MessageCreateParams params = builder.build();
        BetaMessage response;
        try {
            response = client.beta().messages().create(params);
        } catch (AnthropicException e) {
            log.warn("AI {} failed: {}", type, e.getClass().getSimpleName());
            throw new AiUnavailableException("The AI is not available right now. Please try again later.");
        }
        log.info("AI {} written: {} input tokens, {} output tokens", type,
                response.usage().inputTokens(), response.usage().outputTokens());

        Optional<BetaStopReason> stop = response.stopReason();
        if (stop.isEmpty() || !stop.get().equals(BetaStopReason.END_TURN)) {
            // REFUSAL (declined, even by the fallback) or MAX_TOKENS (cut off): don't save half a text.
            log.warn("AI {} stopped early: {}", type, stop.map(Object::toString).orElse("unknown"));
            throw new AiUnavailableException("The AI could not write this text. Please try again or write it yourself.");
        }
        String text = response.content().stream()
                .flatMap(block -> block.text().stream())
                .map(BetaTextBlock::text)
                .collect(Collectors.joining("\n"))
                .strip();
        if (text.isEmpty()) {
            throw new AiUnavailableException("The AI returned no text. Please try again.");
        }
        return text;
    }
}
