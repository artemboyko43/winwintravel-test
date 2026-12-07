package com.winwin.auth.process;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class ProcessService {

    private final DataApiClient dataApiClient;
    private final ProcessingLogRepository logs;
    private final Clock clock;

    public ProcessService(DataApiClient dataApiClient, ProcessingLogRepository logs, Clock clock) {
        this.dataApiClient = dataApiClient;
        this.logs = logs;
        this.clock = clock;
    }

    public ProcessResponse process(UUID userId, String text) {
        String result = dataApiClient.transform(text);
        logs.save(new ProcessingLog(UUID.randomUUID(), userId, text, result, clock.instant()));
        return new ProcessResponse(result);
    }
}
