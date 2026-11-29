package com.workforce.bulkimport.service;

import com.workforce.bulkimport.service.ImportProcessor.RejectedRow;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@RequiredArgsConstructor
public class ImportWorker {
    private final ImportProcessor processor;

    @Scheduled(fixedDelayString = "${app.import.poll-delay-ms:1000}")
    public void poll() {
        for (int item = 0; item < 25; item++) {
            try {
                if (!processor.advance()) {
                    return;
                }
            } catch (RejectedRow failure) {
                // The employee transaction rolled back. Save the row error in a fresh transaction.
                processor.recordFailure(failure);
            }
        }
    }
}