package dev.bluej.android.parser;

import org.eclipse.jdt.internal.compiler.ASTVisitor;
import org.eclipse.jdt.internal.compiler.CompilationResult;
import org.eclipse.jdt.internal.compiler.DefaultErrorHandlingPolicies;
import org.eclipse.jdt.internal.compiler.ast.AbstractMethodDeclaration;
import org.eclipse.jdt.internal.compiler.ast.Annotation;
import org.eclipse.jdt.internal.compiler.ast.Argument;
import org.eclipse.jdt.internal.compiler.ast.ArrayQualifiedTypeReference;
import org.eclipse.jdt.internal.compiler.ast.ArrayTypeReference;
import org.eclipse.jdt.internal.compiler.ast.CompilationUnitDeclaration;
import org.eclipse.jdt.internal.compiler.ast.FieldDeclaration;
import org.eclipse.jdt.internal.compiler.ast.MessageSend;
import org.eclipse.jdt.internal.compiler.ast.MethodDeclaration;
import org.eclipse.jdt.internal.compiler.ast.ParameterizedQualifiedTypeReference;
import org.eclipse.jdt.internal.compiler.ast.ParameterizedSingleTypeReference;
import org.eclipse.jdt.internal.compiler.ast.QualifiedTypeReference;
import org.eclipse.jdt.internal.compiler.ast.SingleNameReference;
import org.eclipse.jdt.internal.compiler.ast.SingleTypeReference;
import org.eclipse.jdt.internal.compiler.ast.TypeDeclaration;
import org.eclipse.jdt.internal.compiler.ast.TypeReference;
import org.eclipse.jdt.internal.compiler.batch.CompilationUnit;
import org.eclipse.jdt.internal.compiler.classfmt.ClassFileConstants;
import org.eclipse.jdt.internal.compiler.impl.CompilerOptions;
import org.eclipse.jdt.internal.compiler.lookup.BlockScope;
import org.eclipse.jdt.internal.compiler.lookup.ClassScope;
import org.eclipse.jdt.internal.compiler.parser.Parser;
import org.eclipse.jdt.internal.compiler.problem.DefaultProblemFactory;
import org.eclipse.jdt.internal.compiler.problem.ProblemReporter;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Parses Java 17 source text using ECJ's standalone parser to extract class kinds,
 * dependency edges, public constructors/methods, and {@code main} entry points.
 */
public class JavaStructureParser {

    private static final Set<String> TEST_METHOD_ANNOTATIONS = Set.of(
            "Test",
            "ParameterizedTest",
            "RepeatedTest",
            "TestFactory",
            "TestTemplate"
    );

    private static final Set<String> TEST_CLASS_ANNOTATIONS = Set.of(
            "RunWith",
            "ExtendWith"
    );

    private final CompilerOptions compilerOptions;

    public JavaStructureParser() {
        this.compilerOptions = new CompilerOptions(Map.of(
                CompilerOptions.OPTION_Source, CompilerOptions.VERSION_17,
                CompilerOptions.OPTION_Compliance, CompilerOptions.VERSION_17,
                CompilerOptions.OPTION_TargetPlatform, CompilerOptions.VERSION_17
        ));
        this.compilerOptions.requestedSourceVersion = null;
    }

    /**
     * Parses a Java compilation unit from source text. Incomplete or syntax-broken input
     * never throws an uncaught exception; any recovered top-level types are returned.
     */
    public List<ClassMetadata> parse(String source) {
        if (source == null || source.isBlank()) {
            return List.of();
        }

        CompilationUnitDeclaration unit = parseCompilationUnit(source);
        if (unit == null || unit.types == null || unit.types.length == 0) {
            return List.of();
        }

        List<ClassMetadata> result = new ArrayList<>();
        for (TypeDeclaration typeDecl : unit.types) {
            if (typeDecl != null && typeDecl.name != null && typeDecl.name.length > 0) {
                result.add(extractClassMetadata(typeDecl));
            }
        }
        return List.copyOf(result);
    }

    private CompilationUnitDeclaration parseCompilationUnit(String source) {
        ProblemReporter reporter = new ProblemReporter(
                DefaultErrorHandlingPolicies.ignoreAllProblems(),
                compilerOptions,
                new DefaultProblemFactory(Locale.ROOT)
        );
        Parser parser = new Parser(reporter, false);
        char[] contents = source.toCharArray();
        CompilationUnit sourceUnit = new CompilationUnit(contents, "Source.java", "UTF-8");
        CompilationResult compilationResult = new CompilationResult(sourceUnit, 0, 1, 0);
        try {
            return parser.parse(sourceUnit, compilationResult);
        } catch (RuntimeException ignored) {
            // Syntax-broken input can still be partially recovered in some cases,
            // or fail inside ECJ error recovery; treat unrecoverable parse as empty.
            return null;
        }
    }

    private ClassMetadata extractClassMetadata(TypeDeclaration typeDecl) {
        String className = new String(typeDecl.name);
        String kind = resolveClassKind(typeDecl);

        Set<DependencyEdge> edges = new LinkedHashSet<>();
        Set<String> inheritanceTargets = new LinkedHashSet<>();
        collectInheritanceEdges(typeDecl, className, kind, edges, inheritanceTargets);
        collectUsesEdges(typeDecl, className, inheritanceTargets, edges);

        List<MemberSignature> constructors = new ArrayList<>();
        List<MemberSignature> methods = new ArrayList<>();
        boolean hasMainMethod = false;

        if (typeDecl.methods != null) {
            boolean isInterface = "interface".equals(kind);
            for (AbstractMethodDeclaration method : typeDecl.methods) {
                if (method == null || method.isClinit() || method.selector == null) {
                    continue;
                }
                if (method.isConstructor()) {
                    if (isPublic(method.modifiers)) {
                        constructors.add(toConstructorSignature(method));
                    }
                } else if (method instanceof MethodDeclaration methodDecl) {
                    boolean accessible = isPublic(methodDecl.modifiers)
                            || (isInterface && !isPrivate(methodDecl.modifiers));
                    if (accessible) {
                        MemberSignature sig = toMethodSignature(methodDecl);
                        methods.add(sig);
                        if (isMainSignature(methodDecl, sig)) {
                            hasMainMethod = true;
                        }
                    }
                }
            }
        }

        return new ClassMetadata(
                className,
                kind,
                List.copyOf(edges),
                List.copyOf(constructors),
                List.copyOf(methods),
                hasMainMethod
        );
    }

    private String resolveClassKind(TypeDeclaration typeDecl) {
        int declKind = TypeDeclaration.kind(typeDecl.modifiers);
        if (declKind == TypeDeclaration.INTERFACE_DECL || declKind == TypeDeclaration.ANNOTATION_TYPE_DECL) {
            return "interface";
        }
        if (declKind == TypeDeclaration.ENUM_DECL) {
            return "enum";
        }
        if (isUnitTest(typeDecl)) {
            return "unit_test";
        }
        if ((typeDecl.modifiers & ClassFileConstants.AccAbstract) != 0) {
            return "abstract";
        }
        return "class";
    }

    private boolean isUnitTest(TypeDeclaration typeDecl) {
        if (hasAnyAnnotation(typeDecl.annotations, TEST_CLASS_ANNOTATIONS)) {
            return true;
        }
        if (typeDecl.superclass != null && "TestCase".equals(simpleName(typeDecl.superclass))) {
            return true;
        }
        if (typeDecl.methods != null) {
            for (AbstractMethodDeclaration method : typeDecl.methods) {
                if (method != null && hasAnyAnnotation(method.annotations, TEST_METHOD_ANNOTATIONS)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasAnyAnnotation(Annotation[] annotations, Set<String> targetSimpleNames) {
        if (annotations == null) {
            return false;
        }
        for (Annotation annotation : annotations) {
            if (annotation != null && annotation.type != null) {
                String simple = simpleName(annotation.type);
                if (targetSimpleNames.contains(simple)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void collectInheritanceEdges(
            TypeDeclaration typeDecl,
            String className,
            String kind,
            Set<DependencyEdge> edges,
            Set<String> inheritanceTargets
    ) {
        if (typeDecl.superclass != null) {
            String superName = simpleName(typeDecl.superclass);
            if (!superName.isEmpty() && !superName.equals(className)) {
                edges.add(new DependencyEdge(className, superName, "extends"));
                inheritanceTargets.add(superName);
            }
        }
        if (typeDecl.superInterfaces != null) {
            String edgeKind = "interface".equals(kind) ? "extends" : "implements";
            for (TypeReference iface : typeDecl.superInterfaces) {
                if (iface == null) {
                    continue;
                }
                String ifaceName = simpleName(iface);
                if (!ifaceName.isEmpty() && !ifaceName.equals(className)) {
                    edges.add(new DependencyEdge(className, ifaceName, edgeKind));
                    inheritanceTargets.add(ifaceName);
                }
            }
        }
    }

    private void collectUsesEdges(
            TypeDeclaration typeDecl,
            String className,
            Set<String> inheritanceTargets,
            Set<DependencyEdge> edges
    ) {
        ASTVisitor visitor = new ASTVisitor() {
            @Override
            public boolean visit(TypeDeclaration nestedType, ClassScope scope) {
                return false;
            }

            @Override
            public boolean visit(TypeDeclaration localType, BlockScope scope) {
                return false;
            }

            @Override
            public boolean visit(SingleTypeReference typeRef, BlockScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(SingleTypeReference typeRef, ClassScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(QualifiedTypeReference typeRef, BlockScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(QualifiedTypeReference typeRef, ClassScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(ArrayTypeReference typeRef, BlockScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(ArrayTypeReference typeRef, ClassScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(ArrayQualifiedTypeReference typeRef, BlockScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(ArrayQualifiedTypeReference typeRef, ClassScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(ParameterizedSingleTypeReference typeRef, BlockScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(ParameterizedSingleTypeReference typeRef, ClassScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(ParameterizedQualifiedTypeReference typeRef, BlockScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(ParameterizedQualifiedTypeReference typeRef, ClassScope scope) {
                recordTypeUse(typeRef);
                return true;
            }

            @Override
            public boolean visit(MessageSend messageSend, BlockScope scope) {
                if (messageSend.receiver instanceof SingleNameReference nameRef && nameRef.token != null && nameRef.token.length > 0) {
                    if (Character.isUpperCase(nameRef.token[0])) {
                        addUseEdge(new String(nameRef.token));
                    }
                }
                return true;
            }

            private void recordTypeUse(TypeReference typeRef) {
                if (typeRef == null || typeRef.isBaseTypeReference()) {
                    return;
                }
                String target = simpleName(typeRef);
                addUseEdge(target);
            }

            private void addUseEdge(String target) {
                if (target.isEmpty() || "void".equals(target) || target.equals(className) || inheritanceTargets.contains(target)) {
                    return;
                }
                edges.add(new DependencyEdge(className, target, "uses"));
            }
        };

        if (typeDecl.fields != null) {
            for (FieldDeclaration field : typeDecl.fields) {
                if (field != null) {
                    field.traverse(visitor, (org.eclipse.jdt.internal.compiler.lookup.MethodScope) null);
                }
            }
        }
        if (typeDecl.methods != null) {
            for (AbstractMethodDeclaration method : typeDecl.methods) {
                if (method != null) {
                    method.traverse(visitor, (ClassScope) null);
                }
            }
        }
    }

    private MemberSignature toConstructorSignature(AbstractMethodDeclaration ctor) {
        return new MemberSignature(
                new String(ctor.selector),
                "",
                extractParameterTypes(ctor.arguments),
                false
        );
    }

    private MemberSignature toMethodSignature(MethodDeclaration method) {
        String returnType = method.returnType == null ? "void" : formatTypeReference(method.returnType);
        boolean isStatic = (method.modifiers & ClassFileConstants.AccStatic) != 0;
        return new MemberSignature(
                new String(method.selector),
                returnType,
                extractParameterTypes(method.arguments),
                isStatic
        );
    }

    private List<String> extractParameterTypes(Argument[] arguments) {
        if (arguments == null || arguments.length == 0) {
            return List.of();
        }
        List<String> params = new ArrayList<>(arguments.length);
        for (Argument arg : arguments) {
            if (arg != null && arg.type != null) {
                params.add(formatTypeReference(arg.type));
            }
        }
        return List.copyOf(params);
    }

    private boolean isMainSignature(MethodDeclaration methodDecl, MemberSignature sig) {
        if (!isPublic(methodDecl.modifiers) || !sig.isStatic()) {
            return false;
        }
        if (!"main".equals(sig.name()) || !"void".equals(sig.returnType())) {
            return false;
        }
        if (sig.parameterTypes().size() != 1) {
            return false;
        }
        String param = sig.parameterTypes().get(0);
        return "String[]".equals(param) || "java.lang.String[]".equals(param) || "String...".equals(param);
    }

    private String simpleName(TypeReference typeRef) {
        char[] last = typeRef.getLastToken();
        return last == null ? "" : new String(last);
    }

    private String formatTypeReference(TypeReference typeRef) {
        char[][] tokens = typeRef.getTypeName();
        if (tokens == null || tokens.length == 0) {
            return typeRef.toString();
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tokens.length; i++) {
            if (i > 0) {
                sb.append('.');
            }
            sb.append(tokens[i]);
        }
        int dims = typeRef.dimensions();
        for (int i = 0; i < dims; i++) {
            sb.append("[]");
        }
        return sb.toString();
    }

    private static boolean isPublic(int modifiers) {
        return (modifiers & ClassFileConstants.AccPublic) != 0;
    }

    private static boolean isPrivate(int modifiers) {
        return (modifiers & ClassFileConstants.AccPrivate) != 0;
    }
}
