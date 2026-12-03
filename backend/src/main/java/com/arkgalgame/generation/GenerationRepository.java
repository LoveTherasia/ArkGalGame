package com.arkgalgame.generation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface GenerationRepository extends JpaRepository<GenerationRecord, Long> {

    List<GenerationRecord> findTop20ByOrderByCreatedAtDesc();
}
