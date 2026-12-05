package com.versestudio.companion.application;

import com.versestudio.ai.application.ModelTier;
import com.versestudio.companion.domain.ContextType;
import com.versestudio.companion.domain.ConversationContext;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Picks the model tier for a turn (ADR 0005 §2, AI-09): the deep model when the writer
 * asks it to think harder, or asks for a review of a whole collection; otherwise everyday.
 */
@Component
public class ModelRouter {

    private static final Pattern REVIEW = Pattern.compile(
            "\\b(review|critique|assess|evaluate|analy[sz]e|feedback)\\b");
    private static final Pattern WHOLE_COLLECTION = Pattern.compile(
            "\\b(collection|manuscript|chapbook|book)\\b");

    public ModelTier tier(boolean thinkHarder, ConversationContext context, String message) {
        if (thinkHarder) {
            return ModelTier.DEEP;
        }
        String text = message.toLowerCase(Locale.ROOT);
        boolean review = REVIEW.matcher(text).find();
        boolean aboutCollection = context.type() == ContextType.COLLECTION || WHOLE_COLLECTION.matcher(text).find();
        return review && aboutCollection ? ModelTier.DEEP : ModelTier.EVERYDAY;
    }
}
