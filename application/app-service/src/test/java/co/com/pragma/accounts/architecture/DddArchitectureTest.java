package co.com.pragma.accounts.architecture;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.assignableTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.equivalentTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;

import co.com.pragma.accounts.model.shared.AggregateRoot;
import co.com.pragma.accounts.model.shared.Entity;
import co.com.pragma.accounts.model.shared.ValueObject;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Reglas de arquitectura DDD (ARQ-O-017). Complementan a HexagonalArchitectureTest.
 * Las reglas que pueden no tener clases candidatas (p. ej. no hay entidades internas
 * en el ejemplo) pasan en vacio: ver archunit.properties (failOnEmptyShould=false).
 */
class DddArchitectureTest {

    private static final String BASE = "co.com.pragma.accounts";
    private static final Pattern CONTEXT_PACKAGE =
        Pattern.compile("^co\\.com\\.pragma\\.accounts\\.(model|ports|usecase)\\.([a-z0-9]+)(\\..*)?$");
    /** Subpaquetes de model/ports/usecase que NO son bounded contexts. */
    private static final Set<String> NOT_A_CONTEXT = Set.of("shared", "exception", "sensitive");

    private static JavaClasses imported;

    @BeforeAll
    static void importClasses() {
        imported = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(BASE);
    }

    // 1. El modelo de dominio es Java puro (sin framework ni reactor).
    @Test
    void domainModelMustBePureJava() {
        noClasses()
            .that().resideInAPackage("..model..")
            .should().dependOnClassesThat().resideInAnyPackage(
                "org.springframework..", "reactor..", "lombok..", "io.r2dbc..", "jakarta..",
                "com.fasterxml..", "tools.jackson..")
            .check(imported);
    }

    @Test
    void domainMustNotKnowTheIso20022Library() {
        noClasses()
            .that().resideInAnyPackage("..model..", "..ports..", "..usecase..")
            .should().dependOnClassesThat().resideInAnyPackage("com.prowidesoftware..")
            .check(imported);
    }

    // 2. Value objects inmutables: records sin setters publicos.
    @Test
    void valueObjectsMustBeRecordsWithoutPublicSetters() {
        classes()
            .that().implement(ValueObject.class)
            .should().beAssignableTo(Record.class)
            .check(imported);
        noMethods()
            .that().areDeclaredInClassesThat().implement(ValueObject.class)
            .and().arePublic()
            .should().haveNameMatching("set[A-Z].*")
            .check(imported);
    }

    // 3. Raices de agregado: sin setters publicos y referencias a otras raices solo por ID.
    @Test
    void aggregateRootsMustNotExposePublicSetters() {
        noMethods()
            .that().areDeclaredInClassesThat().areAssignableTo(AggregateRoot.class)
            .and().arePublic()
            .should().haveNameMatching("set[A-Z].*")
            .check(imported);
    }

    @Test
    void aggregateRootsMustReferenceOtherAggregatesOnlyById() {
        noFields()
            .that().areDeclaredInClassesThat().areAssignableTo(AggregateRoot.class)
            .should().haveRawType(assignableTo(AggregateRoot.class))
            .check(imported);
    }

    // 4. Repositorios: solo raices de agregado, value objects/ids, criterios y tipos JDK/Reactor.
    @Test
    void repositoryPortsMustOnlyExposeAggregatesValueObjectsAndCriteria() {
        ArchCondition<JavaMethod> onlyAllowedTypes = new ArchCondition<>(
            "use only aggregate roots, value objects, criteria, JDK or Reactor types") {
            @Override
            public void check(JavaMethod method, ConditionEvents events) {
                Set<JavaClass> involved = new HashSet<>();
                method.getParameterTypes().forEach(type -> involved.addAll(type.getAllInvolvedRawTypes()));
                involved.addAll(method.getReturnType().getAllInvolvedRawTypes());
                for (JavaClass type : involved) {
                    if (!isAllowedInRepository(type)) {
                        events.add(SimpleConditionEvent.violated(
                            method, method.getFullName() + " uses " + type.getName()));
                    }
                }
            }
        };
        methods()
            .that().areDeclaredInClassesThat(resideInAPackage("..ports..").and(simpleNameEndingWith("Repository")))
            .should(onlyAllowedTypes)
            .check(imported);
    }

    // 5. Contextos independientes: un contexto no depende de otro (con uno solo la regla igual existe).
    @Test
    void boundedContextsMustNotDependOnEachOther() {
        ArchCondition<JavaClass> noOtherContext = new ArchCondition<>("not depend on another bounded context") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                String own = contextOf(item).orElseThrow();
                for (Dependency dependency : item.getDirectDependenciesFromSelf()) {
                    Optional<String> target = contextOf(dependency.getTargetClass());
                    if (target.isPresent() && !target.get().equals(own)) {
                        events.add(SimpleConditionEvent.violated(item, dependency.getDescription()));
                    }
                }
            }
        };
        classes()
            .that(DescribedPredicate.describe("belong to a bounded context", c -> contextOf(c).isPresent()))
            .should(noOtherContext)
            .check(imported);
    }

    // 6. Entidades internas (Entity que no es raiz) no se usan fuera del paquete de su agregado.
    @Test
    void innerEntitiesMustNotBeUsedOutsideTheirAggregatePackage() {
        ArchCondition<JavaClass> onlyUsedInOwnPackage = new ArchCondition<>("only be used inside its own package") {
            @Override
            public void check(JavaClass item, ConditionEvents events) {
                for (Dependency dependency : item.getDirectDependenciesToSelf()) {
                    if (!dependency.getOriginClass().getPackageName().equals(item.getPackageName())) {
                        events.add(SimpleConditionEvent.violated(item, dependency.getDescription()));
                    }
                }
            }
        };
        classes()
            .that(assignableTo(Entity.class)
                .and(DescribedPredicate.not(assignableTo(AggregateRoot.class)))
                .and(DescribedPredicate.not(equivalentTo(Entity.class))))
            .should(onlyUsedInOwnPackage)
            .check(imported);
    }

    private static boolean isAllowedInRepository(JavaClass type) {
        return type.isPrimitive()
            || type.getPackageName().startsWith("java.")
            || type.getPackageName().startsWith("reactor.")
            || type.isAssignableTo(AggregateRoot.class)
            || type.isAssignableTo(ValueObject.class)
            || type.getSimpleName().endsWith("Criteria");
    }

    private static Optional<String> contextOf(JavaClass javaClass) {
        Matcher matcher = CONTEXT_PACKAGE.matcher(javaClass.getPackageName());
        if (matcher.matches() && !NOT_A_CONTEXT.contains(matcher.group(2))) {
            return Optional.of(matcher.group(2));
        }
        return Optional.empty();
    }
}
