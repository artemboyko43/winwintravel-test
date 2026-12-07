package com.winwin.auth.process;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessingLogRepository extends JpaRepository<ProcessingLog, UUID> {
}
