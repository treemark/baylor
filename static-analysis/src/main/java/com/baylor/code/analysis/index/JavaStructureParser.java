package com.baylor.code.analysis.index;

import com.baylor.code.analysis.model.edge.AnnotatesEdge;
import com.baylor.code.analysis.model.edge.CallsEdge;
import com.baylor.code.analysis.model.edge.ImplementsEdge;
import com.baylor.code.analysis.model.edge.ReferencesFieldEdge;
import com.baylor.code.analysis.model.node.ClassKind;
import com.baylor.code.analysis.model.node.FileNode;
import com.baylor.code.analysis.model.node.JavaClassNode;
import com.baylor.code.analysis.model.node.JavaFieldNode;
import com.baylor.code.analysis.model.node.JavaImportNode;
import com.baylor.code.analysis.model.node.JavaMethodNode;
import com.baylor.code.analysis.model.node.JavaParameterNode;
import com.baylor.code.analysis.repository.AnnotatesEdgeRepository;
import com.baylor.code.analysis.repository.CallsEdgeRepository;
import com.baylor.code.analysis.repository.FileNodeRepository;
import com.baylor.code.analysis.repository.ImplementsEdgeRepository;
import com.baylor.code.analysis.repository.JavaClassNodeRepository;
import com.baylor.code.analysis.repository.JavaFieldNodeRepository;
import com.baylor.code.analysis.repository.JavaImportNodeRepository;
import com.baylor.code.analysis.repository.JavaMethodNodeRepository;
import com.baylor.code.analysis.repository.JavaParameterNodeRepository;
import com.baylor.code.analysis.repository.ReferencesFieldEdgeRepository;
import com.github.javaparser.JavaParser;
import com.github.javaparser.ParseResult;
import com.github.javaparser.ast.AccessSpecifier;
import com.github.javaparser.ast.CompilationUnit;
import com.github.javaparser.ast.ImportDeclaration;
import com.github.javaparser.ast.Modifier;
import com.github.javaparser.ast.NodeList;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.BlockStmt;
import com.github.javaparser.ast.type.Type;
import com.github.javaparser.resolution.declarations.ResolvedFieldDeclaration;
import com.github.javaparser.resolution.declarations.ResolvedMethodDeclaration;
import com.github.javaparser.resolution.types.ResolvedReferenceType;
import com.github.javaparser.resolution.types.ResolvedType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Structural emitter (pipeline step 1): parses one source file with a plain {@link JavaParser}
 * (no symbol solver) and persists its structural nodes — imports, classes (class/interface/enum/
 * record/annotation), methods + parameters, fields — with FQNs stored as strings. Annotation
 * usage ({@link AnnotatesEdge}) and implemented interfaces ({@link ImplementsEdge}) are emitted
 * here too; self-FKs and cross-reference edges are left for {@code ReferenceResolver} (steps 3–5).
 */
@Component
public class JavaStructureParser {

    private static final Logger log = LoggerFactory.getLogger(JavaStructureParser.class);

    private static final Set<String> PRIMITIVES =
            Set.of("byte", "short", "int", "long", "float", "double", "boolean", "char", "void");

    private static final Set<String> JAVA_LANG = Set.of(
            "String", "Object", "Integer", "Long", "Short", "Byte", "Double", "Float", "Boolean",
            "Character", "Number", "Math", "System", "Thread", "Runnable", "StringBuilder",
            "StringBuffer", "Iterable", "Comparable", "CharSequence", "Throwable", "Exception",
            "RuntimeException", "Error", "Class", "Enum", "Void", "Record", "AutoCloseable",
            "Cloneable", "Appendable", "Readable", "StackTraceElement");

    private final JavaClassNodeRepository classRepository;
    private final JavaMethodNodeRepository methodRepository;
    private final JavaParameterNodeRepository parameterRepository;
    private final JavaFieldNodeRepository fieldRepository;
    private final JavaImportNodeRepository importRepository;
    private final AnnotatesEdgeRepository annotatesRepository;
    private final ImplementsEdgeRepository implementsRepository;
    private final CallsEdgeRepository callsRepository;
    private final ReferencesFieldEdgeRepository referencesFieldRepository;
    private final FileNodeRepository fileNodeRepository;
    private final TransactionTemplate transactionTemplate;

    public JavaStructureParser(JavaClassNodeRepository classRepository,
                               JavaMethodNodeRepository methodRepository,
                               JavaParameterNodeRepository parameterRepository,
                               JavaFieldNodeRepository fieldRepository,
                               JavaImportNodeRepository importRepository,
                               AnnotatesEdgeRepository annotatesRepository,
                               ImplementsEdgeRepository implementsRepository,
                               CallsEdgeRepository callsRepository,
                               ReferencesFieldEdgeRepository referencesFieldRepository,
                               FileNodeRepository fileNodeRepository,
                               TransactionTemplate transactionTemplate) {
        this.classRepository = classRepository;
        this.methodRepository = methodRepository;
        this.parameterRepository = parameterRepository;
        this.fieldRepository = fieldRepository;
        this.importRepository = importRepository;
        this.annotatesRepository = annotatesRepository;
        this.implementsRepository = implementsRepository;
        this.callsRepository = callsRepository;
        this.referencesFieldRepository = referencesFieldRepository;
        this.fileNodeRepository = fileNodeRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * Parses {@code absolutePath} and persists its structural nodes in one per-file transaction.
     * Returns true when the file was marked PARSED, false when it failed (marked FAILED).
     */
    public boolean parse(JavaParser parser, UUID fileId, Path absolutePath) {
        CompilationUnit cu = parseUnit(parser, absolutePath);
        if (cu == null) {
            markFailed(fileId);
            return false;
        }
        String packageName = cu.getPackageDeclaration().map(p -> p.getName().asString()).orElse("");
        Map<String, String> imports = buildImportMap(cu);

        Emission emission = new Emission();
        for (ImportDeclaration imp : cu.getImports()) {
            JavaImportNode node = new JavaImportNode();
            node.setImportedFqn(imp.getNameAsString());
            node.setStatic(imp.isStatic());
            node.setWildcard(imp.isAsterisk());
            emission.imports.add(node);
        }
        for (TypeDeclaration<?> type : cu.getTypes()) {
            emitType(type, packageName, packageName, imports, emission);
        }
        persist(fileId, emission);
        return true;
    }

    private CompilationUnit parseUnit(JavaParser parser, Path absolutePath) {
        try {
            ParseResult<CompilationUnit> result = parser.parse(absolutePath);
            if (!result.isSuccessful() || result.getResult().isEmpty()) {
                log.warn("Java parse failed for {}: {}", absolutePath, result.getProblems());
                return null;
            }
            return result.getResult().get();
        } catch (IOException e) {
            log.warn("Could not read {}: {}", absolutePath, e.getMessage());
            return null;
        }
    }

    private void markFailed(UUID fileId) {
        transactionTemplate.executeWithoutResult(status -> {
            FileNode file = fileNodeRepository.getReferenceById(fileId);
            file.setAstStatus(FileNode.AstStatus.FAILED);
            fileNodeRepository.save(file);
        });
    }

    private void persist(UUID fileId, Emission emission) {
        transactionTemplate.executeWithoutResult(status -> {
            // Re-attach the FileNode inside this transaction; child FKs never reference the
            // detached instance the pending query handed us.
            FileNode file = fileNodeRepository.getReferenceById(fileId);
            for (JavaImportNode node : emission.imports) {
                node.setFile(file);
                importRepository.save(node);
            }
            for (ClassEmission cls : emission.classes) {
                cls.node.setFile(file);
                classRepository.save(cls.node);
                for (AnnotationUsage a : cls.annotations) {
                    annotatesRepository.save(annotatesEdge(cls.node.getId(), a));
                }
                for (String fqn : cls.implementsFqns) {
                    implementsRepository.save(implementsEdge(cls.node.getId(), fqn));
                }
                for (MethodEmission m : cls.methods) {
                    m.node.setClassNode(cls.node);
                    methodRepository.save(m.node);
                    for (AnnotationUsage a : m.annotations) {
                        annotatesRepository.save(annotatesEdge(m.node.getId(), a));
                    }
                    for (CallEmission call : m.calls) {
                        callsRepository.save(callsEdge(m.node.getId(), call));
                    }
                    for (String ref : m.fieldRefs) {
                        referencesFieldRepository.save(referencesFieldEdge(m.node.getId(), ref));
                    }
                    for (ParameterEmission p : m.parameters) {
                        p.node.setMethod(m.node);
                        parameterRepository.save(p.node);
                        for (AnnotationUsage a : p.annotations) {
                            annotatesRepository.save(annotatesEdge(p.node.getId(), a));
                        }
                    }
                }
                for (FieldEmission f : cls.fields) {
                    f.node.setClassNode(cls.node);
                    fieldRepository.save(f.node);
                    for (AnnotationUsage a : f.annotations) {
                        annotatesRepository.save(annotatesEdge(f.node.getId(), a));
                    }
                }
            }
            file.setAstStatus(FileNode.AstStatus.PARSED);
            fileNodeRepository.save(file);
        });
    }

    private AnnotatesEdge annotatesEdge(UUID sourceId, AnnotationUsage a) {
        AnnotatesEdge edge = new AnnotatesEdge();
        edge.setSourceId(sourceId);
        edge.setAnnotationFqn(a.fqn());
        edge.setMemberValues(a.memberValues());
        return edge;
    }

    private ImplementsEdge implementsEdge(UUID sourceId, String interfaceFqn) {
        ImplementsEdge edge = new ImplementsEdge();
        edge.setSourceId(sourceId);
        edge.setTargetRef(interfaceFqn);
        return edge;
    }

    private CallsEdge callsEdge(UUID sourceId, CallEmission call) {
        CallsEdge edge = new CallsEdge();
        edge.setSourceId(sourceId);
        edge.setTargetRef(call.targetRef());
        edge.setCallSiteLine(call.line());
        edge.setArgumentCount(call.argumentCount());
        return edge;
    }

    private ReferencesFieldEdge referencesFieldEdge(UUID sourceId, String targetRef) {
        ReferencesFieldEdge edge = new ReferencesFieldEdge();
        edge.setSourceId(sourceId);
        edge.setTargetRef(targetRef);
        return edge;
    }

    private Map<String, String> buildImportMap(CompilationUnit cu) {
        Map<String, String> map = new HashMap<>();
        for (ImportDeclaration imp : cu.getImports()) {
            if (!imp.isStatic() && !imp.isAsterisk()) {
                String fqn = imp.getNameAsString();
                map.put(fqn.substring(fqn.lastIndexOf('.') + 1), fqn);
            }
        }
        return map;
    }

    /** Resolves a (possibly generic/array) type name to a best-effort FQN string, import-first. */
    private static String resolveType(String type, String packageName, Map<String, String> imports) {
        String trimmed = type == null ? "" : type.strip();
        if (trimmed.isEmpty()) {
            return null;
        }
        int generic = trimmed.indexOf('<');
        String base = (generic > 0 ? trimmed.substring(0, generic) : trimmed).strip();
        String suffix = generic > 0 ? trimmed.substring(generic) : "";
        String brackets = "";
        while (base.endsWith("[]")) {
            brackets += "[]";
            base = base.substring(0, base.length() - 2).strip();
        }
        if (PRIMITIVES.contains(base)) {
            return base + brackets + suffix;
        }
        if (base.indexOf('.') > 0) {
            return base + brackets + suffix;
        }
        String resolved = imports.get(base);
        if (resolved == null && JAVA_LANG.contains(base)) {
            resolved = "java.lang." + base;
        }
        if (resolved == null) {
            resolved = packageName.isEmpty() ? base : packageName + "." + base;
        }
        return resolved + brackets + suffix;
    }

    /** Solver-first type resolution: the erased canonical FQN of a type reference (compiler-resolved
     *  via the symbol solver), falling back to the import-guessed {@link #resolveType} string when the
     *  solver cannot resolve it. Compiler-resolved FQNs win because import-guessing is wrong for
     *  wildcard/static imports, nested types, and generics erasure — a wrong string would leave the
     *  deferred FK/edge target unresolved in the later resolution steps. */
    static String resolveTypeFqn(Type type, String packageName, Map<String, String> imports) {
        String fallback = resolveType(type.asString(), packageName, imports);
        try {
            return erasedFqn(type.resolve());
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static String joinModifiers(NodeList<Modifier> mods) {
        if (mods == null || mods.isEmpty()) {
            return null;
        }
        return mods.stream().map(m -> m.getKeyword().asString()).collect(Collectors.joining(","));
    }

    private static List<TypeDeclaration<?>> directNestedTypes(TypeDeclaration<?> type) {
        List<TypeDeclaration<?>> nested = new ArrayList<>();
        for (BodyDeclaration<?> member : type.getMembers()) {
            if (member instanceof TypeDeclaration<?> td) {
                nested.add(td);
            }
        }
        return nested;
    }

    private void emitType(TypeDeclaration<?> type, String packageName, String outerFqn,
                          Map<String, String> imports, Emission emission) {
        String fqn = outerFqn.isEmpty() ? type.getNameAsString() : outerFqn + "." + type.getNameAsString();
        ClassEmission cls = new ClassEmission();
        cls.node.setSimpleName(type.getNameAsString());
        cls.node.setFqn(fqn);
        cls.node.setPackageName(packageName.isEmpty() ? null : packageName);
        cls.node.setModifiers(joinModifiers(type.getModifiers()));
        collectAnnotations(type.getAnnotations(), packageName, imports, cls.annotations);

        if (type instanceof ClassOrInterfaceDeclaration c) {
            cls.node.setKind(c.isInterface() ? ClassKind.INTERFACE : ClassKind.CLASS);
            if (!c.isInterface() && !c.getExtendedTypes().isEmpty()) {
                cls.node.setSuperclassFqn(resolveTypeFqn(c.getExtendedTypes().get(0), packageName, imports));
            }
            for (var t : c.getImplementedTypes()) {
                cls.implementsFqns.add(resolveTypeFqn(t, packageName, imports));
            }
            if (c.isInterface()) {
                for (var t : c.getExtendedTypes()) {
                    cls.implementsFqns.add(resolveTypeFqn(t, packageName, imports));
                }
            }
            for (MethodDeclaration m : c.getMethods()) {
                emitMethod(m, packageName, imports, cls);
            }
            for (ConstructorDeclaration ctor : c.getConstructors()) {
                emitConstructor(ctor, packageName, imports, cls);
            }
            for (FieldDeclaration f : c.getFields()) {
                emitField(f, packageName, imports, cls);
            }
        } else if (type instanceof EnumDeclaration e) {
            cls.node.setKind(ClassKind.ENUM);
            for (EnumConstantDeclaration constant : e.getEntries()) {
                FieldEmission f = new FieldEmission();
                f.node.setName(constant.getNameAsString());
                f.node.setTypeFqn(fqn);
                f.node.setLine(constant.getBegin().map(p -> p.line).orElse(0));
                f.node.setStatic(true);
                f.node.setFinal(true);
                cls.fields.add(f);
            }
            for (MethodDeclaration m : e.getMethods()) {
                emitMethod(m, packageName, imports, cls);
            }
            for (ConstructorDeclaration ctor : e.getConstructors()) {
                emitConstructor(ctor, packageName, imports, cls);
            }
            for (FieldDeclaration f : e.getFields()) {
                emitField(f, packageName, imports, cls);
            }
        } else if (type instanceof RecordDeclaration r) {
            cls.node.setKind(ClassKind.RECORD);
            for (Parameter param : r.getParameters()) {
                FieldEmission f = new FieldEmission();
                f.node.setName(param.getNameAsString());
                f.node.setTypeFqn(resolveTypeFqn(param.getType(), packageName, imports));
                f.node.setLine(param.getBegin().map(p -> p.line).orElse(0));
                cls.fields.add(f);
            }
            for (var t : r.getImplementedTypes()) {
                cls.implementsFqns.add(resolveTypeFqn(t, packageName, imports));
            }
            for (MethodDeclaration m : r.getMethods()) {
                emitMethod(m, packageName, imports, cls);
            }
            for (ConstructorDeclaration ctor : r.getConstructors()) {
                emitConstructor(ctor, packageName, imports, cls);
            }
            for (FieldDeclaration f : r.getFields()) {
                emitField(f, packageName, imports, cls);
            }
        } else if (type instanceof AnnotationDeclaration a) {
            cls.node.setKind(ClassKind.ANNOTATION);
            for (BodyDeclaration<?> member : a.getMembers()) {
                if (member instanceof AnnotationMemberDeclaration amd) {
                    emitAnnotationMember(amd, packageName, imports, cls);
                }
            }
        }

        emission.classes.add(cls);
        for (TypeDeclaration<?> nestedType : directNestedTypes(type)) {
            emitType(nestedType, packageName, fqn, imports, emission);
        }
    }

    private void emitMethod(MethodDeclaration method, String packageName, Map<String, String> imports, ClassEmission cls) {
        MethodEmission m = new MethodEmission();
        m.node.setName(method.getNameAsString());
        String returnType = method.getType().asString();
        m.node.setReturnTypeFqn("void".equals(returnType) ? null : resolveTypeFqn(method.getType(), packageName, imports));
        m.node.setModifiers(joinModifiers(method.getModifiers()));
        m.node.setLineStart(method.getBegin().map(p -> p.line).orElse(0));
        m.node.setLineEnd(method.getEnd().map(p -> p.line).orElse(0));
        m.node.setConstructor(false);
        collectAnnotations(method.getAnnotations(), packageName, imports, m.annotations);
        emitParameters(method.getParameters(), packageName, imports, m);
        String resolvedSig = resolvedSignature(method);
        m.node.setSignature(resolvedSig != null
                ? resolvedSig
                : signature(cls.node.getFqn(), method.getNameAsString(), method.getParameters()));
        m.node.setOverriddenSignature(resolveOverriddenSignature(method));
        m.calls.addAll(extractCallsResolved(method.getBody().orElse(null)));
        m.fieldRefs.addAll(extractFieldRefsResolved(method.getBody().orElse(null)));
        cls.methods.add(m);
    }

    private void emitConstructor(ConstructorDeclaration ctor, String packageName, Map<String, String> imports, ClassEmission cls) {
        MethodEmission m = new MethodEmission();
        m.node.setName(ctor.getNameAsString());
        m.node.setModifiers(joinModifiers(ctor.getModifiers()));
        m.node.setLineStart(ctor.getBegin().map(p -> p.line).orElse(0));
        m.node.setLineEnd(ctor.getEnd().map(p -> p.line).orElse(0));
        m.node.setConstructor(true);
        collectAnnotations(ctor.getAnnotations(), packageName, imports, m.annotations);
        emitParameters(ctor.getParameters(), packageName, imports, m);
        m.node.setSignature(signature(cls.node.getFqn(), ctor.getNameAsString(), ctor.getParameters()));
        m.calls.addAll(extractCallsResolved(ctor.getBody()));
        m.fieldRefs.addAll(extractFieldRefsResolved(ctor.getBody()));
        cls.methods.add(m);
    }

    private void emitAnnotationMember(AnnotationMemberDeclaration member, String packageName,
                                      Map<String, String> imports, ClassEmission cls) {
        MethodEmission m = new MethodEmission();
        m.node.setName(member.getNameAsString());
        m.node.setReturnTypeFqn(resolveTypeFqn(member.getType(), packageName, imports));
        m.node.setLineStart(member.getBegin().map(p -> p.line).orElse(0));
        m.node.setLineEnd(member.getEnd().map(p -> p.line).orElse(0));
        m.node.setConstructor(false);
        m.node.setSignature(cls.node.getFqn() + "." + member.getNameAsString() + "()");
        cls.methods.add(m);
    }

    private void emitField(FieldDeclaration field, String packageName, Map<String, String> imports, ClassEmission cls) {
        String typeFqn = resolveTypeFqn(field.getElementType(), packageName, imports);
        String mods = joinModifiers(field.getModifiers());
        int line = field.getBegin().map(p -> p.line).orElse(0);
        boolean isStatic = field.isStatic();
        boolean isFinal = field.isFinal();
        for (VariableDeclarator var : field.getVariables()) {
            FieldEmission f = new FieldEmission();
            f.node.setName(var.getNameAsString());
            f.node.setTypeFqn(typeFqn);
            f.node.setModifiers(mods);
            f.node.setLine(line);
            f.node.setStatic(isStatic);
            f.node.setFinal(isFinal);
            collectAnnotations(field.getAnnotations(), packageName, imports, f.annotations);
            cls.fields.add(f);
        }
    }

    private void emitParameters(NodeList<Parameter> params, String packageName,
                                Map<String, String> imports, MethodEmission m) {
        int position = 0;
        for (Parameter param : params) {
            ParameterEmission p = new ParameterEmission();
            p.node.setName(param.getNameAsString());
            p.node.setTypeFqn(resolveTypeFqn(param.getType(), packageName, imports));
            p.node.setPosition(position++);
            p.node.setVarargs(param.isVarArgs());
            p.node.setModifiers(joinModifiers(param.getModifiers()));
            collectAnnotations(param.getAnnotations(), packageName, imports, p.annotations);
            m.parameters.add(p);
        }
    }

    private String signature(String classFqn, String name, NodeList<Parameter> params) {
        String types = params.stream().map(p -> p.getType().asString()).collect(Collectors.joining(","));
        return classFqn + "." + name + "(" + types + ")";
    }

    /** Best-effort call-site extraction (no symbol solver): scope-qualified name + argument count. */
    static List<CallEmission> extractCalls(BlockStmt body) {
        List<CallEmission> calls = new ArrayList<>();
        if (body == null) {
            return calls;
        }
        for (MethodCallExpr call : body.findAll(MethodCallExpr.class)) {
            int line = call.getBegin().map(p -> p.line).orElse(0);
            String scope = call.getScope().map(s -> s.toString()).orElse(null);
            String ref = (scope == null || scope.isBlank())
                    ? call.getNameAsString()
                    : scope + "." + call.getNameAsString();
            calls.add(new CallEmission(line, call.getArguments().size(), ref));
        }
        return calls;
    }

    /** Best-effort field-reference extraction (no symbol solver): scope-qualified field name. */
    static List<String> extractFieldRefs(BlockStmt body) {
        List<String> refs = new ArrayList<>();
        if (body == null) {
            return refs;
        }
        for (FieldAccessExpr access : body.findAll(FieldAccessExpr.class)) {
            refs.add(access.getScope().toString() + "." + access.getNameAsString());
        }
        return refs;
    }

    /** Solver-aware call-site extraction: resolves each call to {@code declaringTypeFqn.name},
     *  falling back to the scope-qualified name when the symbol solver cannot resolve it. */
    static List<CallEmission> extractCallsResolved(BlockStmt body) {
        List<CallEmission> calls = new ArrayList<>();
        if (body == null) {
            return calls;
        }
        for (MethodCallExpr call : body.findAll(MethodCallExpr.class)) {
            int line = call.getBegin().map(p -> p.line).orElse(0);
            calls.add(new CallEmission(line, call.getArguments().size(), resolveCallRef(call)));
        }
        return calls;
    }

    static String resolveCallRef(MethodCallExpr call) {
        try {
            return call.resolve().declaringType().getQualifiedName() + "." + call.getNameAsString();
        } catch (RuntimeException e) {
            String scope = call.getScope().map(s -> s.toString()).orElse(null);
            return (scope == null || scope.isBlank())
                    ? call.getNameAsString()
                    : scope + "." + call.getNameAsString();
        }
    }

    /** Solver-aware field-reference extraction: resolves each access to {@code declaringTypeFqn.name},
     *  falling back to the scope-qualified name when the symbol solver cannot resolve it. */
    static List<String> extractFieldRefsResolved(BlockStmt body) {
        List<String> refs = new ArrayList<>();
        if (body == null) {
            return refs;
        }
        for (FieldAccessExpr access : body.findAll(FieldAccessExpr.class)) {
            refs.add(resolveFieldRef(access));
        }
        return refs;
    }

    static String resolveFieldRef(FieldAccessExpr access) {
        try {
            var resolved = access.resolve();
            if (resolved instanceof ResolvedFieldDeclaration field) {
                return field.declaringType().getQualifiedName() + "." + access.getNameAsString();
            }
        } catch (RuntimeException ignored) {
            // fall through to best-effort
        }
        return access.getScope().toString() + "." + access.getNameAsString();
    }

    /** Solver-aware method signature: canonical {@code declaringTypeFqn.name(erasedParamTypes)} for
     *  the resolved method, or null when it cannot be resolved. Stored on {@code signature} so the
     *  override resolver can match {@code overridden_signature} to the overridden method exactly. */
    static String resolvedSignature(MethodDeclaration method) {
        try {
            return canonicalSignature(method.resolve());
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Solver-aware override detection: returns the canonical signature of the method this one
     *  overrides (nearest ancestor declaring an identical name + erased parameter types), or null
     *  when it overrides nothing or resolution fails. Static/private methods never override. */
    static String resolveOverriddenSignature(MethodDeclaration method) {
        if (method.isStatic() || method.isPrivate()) {
            return null;
        }
        try {
            ResolvedMethodDeclaration resolved = method.resolve();
            for (ResolvedReferenceType ancestor : resolved.declaringType().getAncestors(true)) {
                var ancestorDecl = ancestor.getTypeDeclaration().orElse(null);
                if (ancestorDecl == null) {
                    continue;
                }
                for (ResolvedMethodDeclaration candidate : ancestorDecl.getDeclaredMethods()) {
                    if (overrides(resolved, candidate)) {
                        return canonicalSignature(candidate);
                    }
                }
            }
        } catch (RuntimeException e) {
            // resolution not available — leave null
        }
        return null;
    }

    private static boolean overrides(ResolvedMethodDeclaration resolved, ResolvedMethodDeclaration candidate) {
        if (!candidate.getName().equals(resolved.getName())
                || candidate.getNumberOfParams() != resolved.getNumberOfParams()
                || candidate.isStatic()
                || candidate.accessSpecifier() == AccessSpecifier.PRIVATE) {
            return false;
        }
        for (int i = 0; i < resolved.getNumberOfParams(); i++) {
            if (!erasedFqn(resolved.getParam(i).getType()).equals(erasedFqn(candidate.getParam(i).getType()))) {
                return false;
            }
        }
        return true;
    }

    private static String canonicalSignature(ResolvedMethodDeclaration method) {
        String params = IntStream.range(0, method.getNumberOfParams())
                .mapToObj(i -> erasedFqn(method.getParam(i).getType()))
                .collect(Collectors.joining(","));
        return method.declaringType().getQualifiedName() + "." + method.getName() + "(" + params + ")";
    }

    private static String erasedFqn(ResolvedType type) {
        if (type.isReferenceType()) {
            return type.asReferenceType().getQualifiedName();
        }
        return type.describe();
    }

    /** Solver-first annotation resolution: the annotation type's qualified name (compiler-resolved),
     *  falling back to the import-guessed string when the symbol solver cannot resolve it. */
    static String resolveAnnotationFqn(AnnotationExpr annotation, String packageName, Map<String, String> imports) {
        try {
            return annotation.resolve().getQualifiedName();
        } catch (RuntimeException e) {
            return resolveType(annotation.getNameAsString(), packageName, imports);
        }
    }

    private void collectAnnotations(List<AnnotationExpr> annotations, String packageName,
                                    Map<String, String> imports, List<AnnotationUsage> out) {
        for (AnnotationExpr annotation : annotations) {
            String fqn = resolveAnnotationFqn(annotation, packageName, imports);
            out.add(new AnnotationUsage(fqn, memberValuesJson(annotation)));
        }
    }

    private String memberValuesJson(AnnotationExpr annotation) {
        Map<String, String> values = new LinkedHashMap<>();
        if (annotation instanceof SingleMemberAnnotationExpr single) {
            values.put("value", exprToJson(single.getMemberValue()));
        } else if (annotation instanceof NormalAnnotationExpr normal) {
            for (var pair : normal.getPairs()) {
                values.put(pair.getNameAsString(), exprToJson(pair.getValue()));
            }
        }
        if (values.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (!first) {
                sb.append(",");
            }
            sb.append('"').append(e.getKey()).append("\":").append(e.getValue());
            first = false;
        }
        return sb.append("}").toString();
    }

    private String exprToJson(Expression expr) {
        if (expr instanceof StringLiteralExpr s) return "\"" + jsonString(s.getValue()) + "\"";
        if (expr instanceof TextBlockLiteralExpr t) return "\"" + jsonString(t.getValue()) + "\"";
        if (expr instanceof BooleanLiteralExpr b) return b.getValue() ? "true" : "false";
        if (expr instanceof IntegerLiteralExpr i) return i.getValue();
        if (expr instanceof LongLiteralExpr l) return l.getValue();
        if (expr instanceof DoubleLiteralExpr d) {
            String v = d.getValue();
            return ("NaN".equals(v) || "Infinity".equals(v) || "-Infinity".equals(v))
                    ? "\"" + jsonString(v) + "\""
                    : v;
        }
        if (expr instanceof CharLiteralExpr c) return "\"" + jsonString(c.getValue()) + "\"";
        if (expr instanceof NullLiteralExpr) return "null";
        return "\"" + jsonString(expr.toString()) + "\"";
    }

    /** Escapes a string for embedding as a JSON string value (text blocks, newlines, control chars). */
    private static String jsonString(String value) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    private static final class Emission {
        final List<JavaImportNode> imports = new ArrayList<>();
        final List<ClassEmission> classes = new ArrayList<>();
    }

    private static final class ClassEmission {
        final JavaClassNode node = new JavaClassNode();
        final List<String> implementsFqns = new ArrayList<>();
        final List<AnnotationUsage> annotations = new ArrayList<>();
        final List<MethodEmission> methods = new ArrayList<>();
        final List<FieldEmission> fields = new ArrayList<>();
    }

    private static final class MethodEmission {
        final JavaMethodNode node = new JavaMethodNode();
        final List<AnnotationUsage> annotations = new ArrayList<>();
        final List<ParameterEmission> parameters = new ArrayList<>();
        final List<CallEmission> calls = new ArrayList<>();
        final List<String> fieldRefs = new ArrayList<>();
    }

    private static final class ParameterEmission {
        final JavaParameterNode node = new JavaParameterNode();
        final List<AnnotationUsage> annotations = new ArrayList<>();
    }

    private static final class FieldEmission {
        final JavaFieldNode node = new JavaFieldNode();
        final List<AnnotationUsage> annotations = new ArrayList<>();
    }

    private record AnnotationUsage(String fqn, String memberValues) {
    }

    /** A call site within a method body: source line, argument count, and a best-effort reference. */
    record CallEmission(int line, int argumentCount, String targetRef) {
    }
}





