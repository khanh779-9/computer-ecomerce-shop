package com.techzone.engagement.interfaces.rest.dto;

import com.techzone.engagement.domain.model.RepairStep;

import java.time.Instant;
import java.util.List;

public record RepairStepResponse(
        String step,
        String title,
        String description,
        Boolean completed,
        Instant eventAt
) {
    public static RepairStepResponse from(RepairStep step) {
        return new RepairStepResponse(
                step.step(), step.title(), step.description(), step.completed(), step.eventAt());
    }

    public static List<RepairStepResponse> from(List<RepairStep> steps) {
        if (steps == null) {
            return null;
        }
        return steps.stream().map(RepairStepResponse::from).toList();
    }
}
