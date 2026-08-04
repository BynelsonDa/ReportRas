package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.TestRun;

public interface ExecutionMatchingService {
    void tryFulfill(TestRun run);
}
