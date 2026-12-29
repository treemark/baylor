package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.IndexSourceNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface IndexSourceNodeRepository extends JpaRepository<IndexSourceNode, UUID> {
}
