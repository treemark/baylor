package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.JavaLibraryNode;
import com.baylor.code.analysis.repository.JavaLibraryNodeRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;

/**
 * Concurrent-safe find-or-create for {@link JavaLibraryNode}, keyed by the V7 identity
 * {@code (group_id, artifact_id, resolved_version)}.
 *
 * <p>Libraries are shared across projects, and projects are parsed on parallel workers, so two
 * workers can resolve the same artifact at once. The {@code synchronized} method serializes
 * find-or-create within this JVM, and each create runs in its own immediately-committed
 * transaction (the call is made outside any outer transaction), so a later worker's lookup sees
 * the committed row. The DB {@code UNIQUE} constraint remains the cross-JVM safety net: a race
 * that slips past the lock is caught as a {@link DataIntegrityViolationException} and re-queried.</p>
 */
@Component
public class JavaLibraryNodeService {

    /** Reserved coordinate for the synthetic JDK library backing JDK-only types (which have no Maven
     *  artifact). {@code jdk:jdk} cannot collide with a real dependency coordinate. */
    public static final String JDK_GROUP_ID = "jdk";
    public static final String JDK_ARTIFACT_ID = "jdk";

    private final JavaLibraryNodeRepository repository;
    private final TransactionTemplate transactionTemplate;

    public JavaLibraryNodeService(JavaLibraryNodeRepository repository,
                                  TransactionTemplate transactionTemplate) {
        this.repository = repository;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * Finds or creates the library for a dependency coordinate.
     *
     * @param version         declared version (may be null when BOM/platform-managed)
     * @param resolvedVersion effective version after conflict resolution (the identity key)
     */
    public synchronized JavaLibraryNode findOrCreate(String groupId, String artifactId,
                                                     String version, String resolvedVersion) {
        String effective = resolvedVersion == null || resolvedVersion.isBlank()
                ? (version == null || version.isBlank() ? "" : version)
                : resolvedVersion;

        Optional<JavaLibraryNode> existing =
                repository.findByGroupIdAndArtifactIdAndResolvedVersion(groupId, artifactId, effective);
        if (existing.isPresent()) {
            return existing.get();
        }

        try {
            return transactionTemplate.execute(status -> {
                JavaLibraryNode node = new JavaLibraryNode();
                node.setGroupId(groupId);
                node.setArtifactId(artifactId);
                node.setVersion(version == null || version.isBlank() ? null : version);
                node.setResolvedVersion(effective);
                return repository.save(node);
            });
        } catch (DataIntegrityViolationException e) {
            // Lost a cross-JVM race: the other side committed first.
            return repository.findByGroupIdAndArtifactIdAndResolvedVersion(groupId, artifactId, effective)
                    .orElseThrow(() -> e);
        }
    }

    /** Finds or creates the synthetic JDK library ({@code jdk:jdk:<spec-version>}), backing JDK-only
     *  types that have no dependency artifact. */
    public synchronized JavaLibraryNode findOrCreateJdk() {
        String version = System.getProperty("java.specification.version");
        return findOrCreate(JDK_GROUP_ID, JDK_ARTIFACT_ID, version, version);
    }
}
