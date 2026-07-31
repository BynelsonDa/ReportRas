package com.royalnet.qareports.service;

import com.royalnet.qareports.dto.Dtos.RunStats;
import com.royalnet.qareports.entity.TestRun;
import com.royalnet.qareports.repository.TestRunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/**
 * Métricas agregadas de corridas. Va aparte de RunQueryService porque no
 * comparten nada: uno traduce entidades a DTOs de lectura, éste agrega.
 *
 * La agregación se hace en memoria y no en SQL: con el volumen del piloto la
 * diferencia es nula, y a cambio toda la lógica queda cubierta por tests
 * unitarios sin base de datos (ver RunStatsAggregator).
 */
@Service
@RequiredArgsConstructor
public class RunStatsService {

    private final TestRunRepository runRepository;

    @Transactional(readOnly = true)
    public RunStats stats() {
        List<TestRun> corridas = runRepository.findAllWithProjectAndUser();

        return RunStats.builder()
                .general(RunStatsAggregator.general(corridas))
                .byUser(RunStatsAggregator.byUser(corridas))
                .byProject(RunStatsAggregator.byProject(corridas))
                .trend(RunStatsAggregator.trend(corridas, LocalDate.now()))
                .build();
    }
}
