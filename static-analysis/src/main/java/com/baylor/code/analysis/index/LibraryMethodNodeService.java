package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.repository.JavaClassNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

/**
 * Concurrent-safe find-or-create for library-backed {@link JavaMethodNode}s — methods declared in a
 * dependent library or the JDK, which have no source file. Deduped by {@code (class_id, name)}: the
 * first matching method wins, matching {@link CallFieldResolver}'s name-keyed resolution.
 *
 * <p>Each create runs in its own immediately-committed transaction, and the {@code synchronized}
 * method serializes find-or-create within this JVM (the indexer is single-JVM). There is no DB
 * unique index because a global {@code (class_id, name)} index would break source-method overloads.</p>
 */
@Component
public class LibraryMethodNodeService {

    private final JavaMethodNodeRepository methodRepository;
    private final JavaClassNodeRepository classRepository;
    private final TransactionTemplate transactionTemplate;

    public LibraryMethodNodeService(JavaMethodNodeRepository methodRepository,
                                    JavaClassNodeRepository classRepository,
                                    TransactionTemplate transactionTemplate) {
        this.methodRepository = methodRepository;
        this.classRepository = classRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /** Finds the method node under {@code classId} named {@code name}, creating it on first sight. */
    public synchronized JavaMethodNode findOrCreate(UUID classId, String name,
                                                    String signature, String returnTypeFqn) {
        List<JavaMethodNode> existing = methodRepository.findByClassIdAndName(classId, name);
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        try {
            return transactionTemplate.execute(status -> {
                JavaMethodNode node = new JavaMethodNode();
                node.setClassNode(classRepository.getReferenceById(classId));
                node.setName(name);
                node.setSignature(signature);
                node.setReturnTypeFqn(returnTypeFqn);
                node.setConstructor(false);
                node.setLineStart(0);
                node.setLineEnd(0);
                return methodRepository.save(node);
            });
        } catch (DataIntegrityViolationException e) {
            // Lost a cross-JVM race: the other side committed first.
            return methodRepository.findByClassIdAndName(classId, name).stream()
                    .findFirst()
                    .orElseThrow(() -> e);
        }
    }
}
