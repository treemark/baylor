package com.baylor.code.analysis.repository;

import com.baylor.code.analysis.model.node.LineNode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface LineNodeRepository extends JpaRepository<LineNode, UUID> {
}
