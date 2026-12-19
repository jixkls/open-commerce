package io.github.jixkls.opencommerce;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.CompositeArchRule;
import io.github.jixkls.opencommerce.shared.persistence.QuerydslConfig;
import io.github.jixkls.testfixture.forbidden.CriteriaModificationCaller;
import io.github.jixkls.testfixture.forbidden.CriteriaQueryCaller;
import io.github.jixkls.testfixture.forbidden.JdbcClientUser;
import io.github.jixkls.testfixture.forbidden.JdbcTemplateUser;
import io.github.jixkls.testfixture.forbidden.NamedParameterJdbcTemplateUser;
import io.github.jixkls.testfixture.forbidden.MutationQueryCaller;
import io.github.jixkls.testfixture.forbidden.NamedNativeQueryEntity;
import io.github.jixkls.testfixture.forbidden.NamedQueryEntity;
import io.github.jixkls.testfixture.forbidden.NativeQueryAnnotationRepository;
import io.github.jixkls.testfixture.forbidden.NativeQueryCaller;
import io.github.jixkls.testfixture.forbidden.QueryAnnotationRepository;
import io.github.jixkls.testfixture.forbidden.SelectionQueryCaller;
import io.github.jixkls.testfixture.forbidden.SessionQueryCaller;
import io.github.jixkls.testfixture.forbidden.StringQueryCaller;
import io.github.jixkls.testfixture.forbidden.StringQueryWithoutResultTypeCaller;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;

class ArchitectureRulesTest {

    private static final String PRODUCTION_PACKAGE = "io.github.jixkls.opencommerce";

    private static final List<String> STRING_QUERY_ANNOTATIONS = List.of(
            "org.springframework.data.jpa.repository.Query",
            "org.springframework.data.jpa.repository.NativeQuery",
            "jakarta.persistence.NamedQuery",
            "jakarta.persistence.NamedQueries",
            "jakarta.persistence.NamedNativeQuery",
            "jakarta.persistence.NamedNativeQueries",
            "org.hibernate.annotations.NamedQuery",
            "org.hibernate.annotations.NamedNativeQuery");

    private static final ArchRule NO_STRING_QUERY_ANNOTATIONS = noClasses()
            .should().dependOnClassesThat(DescribedPredicate.describe("are string query annotations",
                    (JavaClass javaClass) -> STRING_QUERY_ANNOTATIONS.contains(javaClass.getFullName())))
            .as("Production code must not use @Query, @NativeQuery or Named(Native)Query annotations");

    private static final ArchRule NO_STRING_QUERY_CREATION = noClasses()
            .should().callMethodWhere(stringQueryCreationOnEntityManager())
            .as("Production code must not call create...Query(String...) on EntityManager or a subtype; "
                    + "criteria overloads are allowed");

    private static final ArchRule NO_JDBC_TEMPLATE = noClasses()
            .should().dependOnClassesThat().haveFullyQualifiedName("org.springframework.jdbc.core.JdbcTemplate")
            .orShould().dependOnClassesThat().haveFullyQualifiedName(
                    "org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate")
            .orShould().dependOnClassesThat().haveFullyQualifiedName("org.springframework.jdbc.core.simple.JdbcClient")
            .as("Production code must not use JdbcTemplate, NamedParameterJdbcTemplate or JdbcClient");

    private static final ArchRule NO_STRING_QUERIES = CompositeArchRule
            .of(NO_STRING_QUERY_ANNOTATIONS)
            .and(NO_STRING_QUERY_CREATION)
            .and(NO_JDBC_TEMPLATE);

    private static final JavaClasses PRODUCTION_CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(PRODUCTION_PACKAGE);

    /** Matches create...Query calls whose first parameter is a String, on EntityManager or any subtype (e.g. Session). */
    private static DescribedPredicate<JavaMethodCall> stringQueryCreationOnEntityManager() {
        return DescribedPredicate.describe("create...Query(String...) on EntityManager", call ->
                call.getTargetOwner().isAssignableTo(EntityManager.class)
                        && call.getName().matches("create\\w*Query")
                        && call.getTarget().getRawParameterTypes().stream().findFirst()
                        .map(parameterType -> parameterType.isEquivalentTo(String.class)).orElse(false));
    }

    private static JavaClasses classesOf(Class<?>... classes) {
        return new ClassFileImporter().importClasses(classes);
    }

    @Test
    void productionCodeHasNoStringQueries() {
        NO_STRING_QUERIES.check(PRODUCTION_CLASSES);
    }

    @Test
    void importsProductionClasses() {
        assertThat(PRODUCTION_CLASSES.contain(OpenCommerceApplication.class)).isTrue();
        assertThat(PRODUCTION_CLASSES.contain(QuerydslConfig.class)).isTrue();
    }

    @Test
    void ruleCatchesQueryAnnotation() {
        assertRuleFails(NO_STRING_QUERY_ANNOTATIONS, QueryAnnotationRepository.class);
        assertRuleFails(NO_STRING_QUERIES, QueryAnnotationRepository.class);
    }

    @Test
    void ruleCatchesNativeQueryAnnotation() {
        assertRuleFails(NO_STRING_QUERY_ANNOTATIONS, NativeQueryAnnotationRepository.class);
        assertRuleFails(NO_STRING_QUERIES, NativeQueryAnnotationRepository.class);
    }

    @Test
    void ruleCatchesNamedQueryAnnotations() {
        assertRuleFails(NO_STRING_QUERY_ANNOTATIONS, NamedQueryEntity.class);
        assertRuleFails(NO_STRING_QUERY_ANNOTATIONS, NamedNativeQueryEntity.class);
        assertRuleFails(NO_STRING_QUERIES, NamedQueryEntity.class);
    }

    @Test
    void ruleCatchesCreateNativeQuery() {
        assertRuleFails(NO_STRING_QUERY_CREATION, NativeQueryCaller.class);
        assertRuleFails(NO_STRING_QUERIES, NativeQueryCaller.class);
    }

    @Test
    void ruleCatchesCreateQueryWithString() {
        assertRuleFails(NO_STRING_QUERY_CREATION, StringQueryCaller.class);
        assertRuleFails(NO_STRING_QUERY_CREATION, StringQueryWithoutResultTypeCaller.class);
        assertRuleFails(NO_STRING_QUERIES, StringQueryCaller.class);
    }

    @Test
    void ruleCatchesStringQueriesThroughEntityManagerSubtype() {
        assertRuleFails(NO_STRING_QUERY_CREATION, SessionQueryCaller.class);
        assertRuleFails(NO_STRING_QUERY_CREATION, SelectionQueryCaller.class);
        assertRuleFails(NO_STRING_QUERY_CREATION, MutationQueryCaller.class);
        assertRuleFails(NO_STRING_QUERIES, SelectionQueryCaller.class);
    }

    @Test
    void ruleCatchesJdbcTemplate() {
        assertRuleFails(NO_JDBC_TEMPLATE, JdbcTemplateUser.class);
        assertRuleFails(NO_JDBC_TEMPLATE, NamedParameterJdbcTemplateUser.class);
        assertRuleFails(NO_STRING_QUERIES, JdbcTemplateUser.class);
    }

    @Test
    void ruleCatchesJdbcClient() {
        assertRuleFails(NO_JDBC_TEMPLATE, JdbcClientUser.class);
        assertRuleFails(NO_STRING_QUERIES, JdbcClientUser.class);
    }

    @Test
    void criteriaQueryIsAllowed() {
        assertThatCode(() -> NO_STRING_QUERIES.check(
                classesOf(CriteriaQueryCaller.class, CriteriaModificationCaller.class))).doesNotThrowAnyException();
    }

    private static void assertRuleFails(ArchRule rule, Class<?> fixture) {
        assertThatThrownBy(() -> rule.check(classesOf(fixture))).isInstanceOf(AssertionError.class);
    }
}
