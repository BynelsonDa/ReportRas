package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.QaModule;
import com.royalnet.qareports.entity.TestResult;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TestResultRepository extends JpaRepository<TestResult, Long> {
    List<TestResult> findByModule(QaModule module);
}
