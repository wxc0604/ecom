package com.ecom.ai.controller;

import com.ecom.ai.service.UsageStatsService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/stats")
@RequiredArgsConstructor
public class StatsController {

    private final UsageStatsService usageStats;

    @GetMapping
    public Map<String, Object> stats() {
        return usageStats.snapshot();
    }
}
