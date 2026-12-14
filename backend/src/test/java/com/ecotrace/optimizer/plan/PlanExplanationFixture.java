package com.ecotrace.optimizer.plan;

import com.ecotrace.optimizer.plan.PlanExplanationDtos.ExplainedPlan;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

final class PlanExplanationFixture {
    static final JsonMapper JSON = new JsonMapper();
    private static final Path PATH = Path.of("..", "ai-service", "tests", "fixtures", "d6");

    private PlanExplanationFixture() {}

    static String read(String file) throws IOException {
        return Files.readString(PATH.resolve(file));
    }

    static ExplainedPlan standard() throws IOException {
        return JSON.readValue(read("explained-100m.json"), ExplainedPlan.class);
    }

    static PlanRequest request() throws IOException {
        return JSON.readValue(read("plan-request.json"), PlanRequest.class);
    }

    static PlanResponse variant(Consumer<ObjectNode> mutate) throws IOException {
        ObjectNode tree = (ObjectNode) JSON.readTree(read("explained-100m.json")).get("plan");
        mutate.accept(tree);
        return JSON.treeToValue(tree, PlanResponse.class);
    }

    static ObjectNode totals(ObjectNode plan) {
        return (ObjectNode) plan.get("totals");
    }
}
