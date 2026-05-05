package com.royalnet.qareports.repository;

import com.royalnet.qareports.entity.ModuleFile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ModuleFileRepository extends JpaRepository<ModuleFile, Long> {
    List<ModuleFile> findByModuleIdOrderByUploadedAtDesc(Long moduleId);
    void deleteByModuleId(Long moduleId);
}
