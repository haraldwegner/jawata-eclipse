package org.jawata.eclipse.screens;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.UnaryOperator;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * One call a screen's page may make (Sprint 28k, Amendment 3): the question the person is asked first, if any, how long the answer may take
 * before the page is told it did not come, and what answers it. The question is asked before the deadline starts, so a person reading it is
 * never counted as the engine being slow. A reading is bounded by seconds; a store verb that rewrites the store is bounded by minutes.
 *
 * @param deadline how long the answer may take, given the call's arguments
 * @param question what the person must say yes to before anything is done, given the call's arguments; empty when nothing is asked
 * @param answer   takes the call's arguments and gives its value; a failure is an exception whose message the page shows
 */
public record ScreenCall(Function<JsonNode, Duration> deadline, Function<JsonNode, Optional<String>> question, UnaryOperator<JsonNode> answer) {

    /**
     * A call that asks the person nothing and has the same deadline whatever it is given.
     *
     * @param deadline how long the answer may take
     * @param answer   takes the call's arguments and gives its value
     */
    public ScreenCall(Duration deadline, UnaryOperator<JsonNode> answer) {
        this(args -> deadline, args -> Optional.empty(), answer);
    }
}
