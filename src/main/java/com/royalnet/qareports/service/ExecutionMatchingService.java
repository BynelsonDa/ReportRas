package com.royalnet.qareports.service;

import com.royalnet.qareports.entity.TestRun;

public interface ExecutionMatchingService {
    boolean tryFulfill(TestRun run);
}
