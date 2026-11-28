package lk.qrmenu.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import org.springframework.data.repository.Repository;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Enforces the new flat module layout mandated by the product owner:
 *   per-module folders: controller | service | repository | dto | exception | config
 *   shared root        : shared.model | shared.repository | shared.service | shared.controller |
 *                        shared.dto | shared.exception | shared.config | shared.tenancy |
 *                        shared.ratelimit | shared.storage | shared.web
 *
 * Sample cross-module rule: {@code menu} may not reach into {@code order.repository}.
 */
@AnalyzeClasses(
        packages = "lk.qrmenu",
        importOptions = {ImportOption.DoNotIncludeTests.class}
)
public class ModuleBoundariesTest {

    // ----- Layer residency rules ------------------------------------------------------------

    /** Controllers (RestController) must live in a {@code ..controller..} package. */
    @ArchTest
    static final ArchRule rest_controllers_reside_in_controller_packages =
            classes()
                    .that().areAnnotatedWith(RestController.class)
                    .should().resideInAPackage("..controller..")
                    .because("New layout: every REST controller lives in <module>.controller or shared.controller.");

    /** Spring Data repositories must live in a {@code ..repository..} package. */
    @ArchTest
    static final ArchRule repositories_reside_in_repository_packages =
            classes()
                    .that().areAssignableTo(Repository.class)
                    .should().resideInAPackage("..repository..")
                    .because("New layout: every Spring Data repository lives in <module>.repository or shared.repository.");

    /** @Service beans must live in a {@code ..service..} package. */
    @ArchTest
    static final ArchRule services_reside_in_service_packages =
            classes()
                    .that().areAnnotatedWith(Service.class)
                    .should().resideInAPackage("..service..")
                    .because("New layout: every @Service lives in <module>.service or shared.service.");

    /** ALL JPA @Entity classes live in {@code lk.qrmenu.shared.model..}. */
    @ArchTest
    static final ArchRule entities_live_only_in_shared_model =
            classes()
                    .that().areAnnotatedWith(Entity.class)
                    .should().resideInAPackage("lk.qrmenu.shared.model..")
                    .because("Single entity registry: all JPA entities live under lk.qrmenu.shared.model.");

    /** DTO records must live in a {@code ..dto..} package when classified as such.
     *  We assert the shape by naming convention: any class ending in "Dto" or "Request"/"Response"
     *  (produced by controllers) must sit in a {@code ..dto..} package. */
    @ArchTest
    static final ArchRule dto_naming_lives_in_dto_packages =
            classes()
                    .that().haveSimpleNameEndingWith("Dto")
                    .or().haveSimpleNameEndingWith("Request")
                    .or().haveSimpleNameEndingWith("Response")
                    .should().resideInAnyPackage("..dto..", "..config..")
                    .allowEmptyShould(true)
                    .because("DTO shapes live in <module>.dto or shared.dto. Empty allowed while Phase 1 has no DTOs yet.");

    // ----- Controllers must not return JPA entities (rule 9) --------------------------------

    /** AC2: a controller must never depend on a JPA {@link Entity} type. */
    @ArchTest
    static final ArchRule controllers_do_not_depend_on_entities =
            noClasses()
                    .that().areAnnotatedWith(RestController.class)
                    .should().dependOnClassesThat().areAnnotatedWith(Entity.class)
                    .because("Controllers return DTO records, never JPA entities (rule 9, CLAUDE.md).");

    // ----- Repository layer isolation -------------------------------------------------------

    /** Repositories may only depend on shared.model, Spring Data, Jakarta Persistence
     *  (plus java.*, Spring data query infra). No service / controller references. */
    @ArchTest
    static final ArchRule repositories_do_not_depend_on_services_or_controllers =
            noClasses()
                    .that().resideInAPackage("..repository..")
                    .should().dependOnClassesThat().resideInAnyPackage("..service..", "..controller..")
                    .because("Repository layer is a thin persistence port — services/controllers must not leak into it.");

    // ----- Cross-module boundaries ----------------------------------------------------------

    /** Sample rule: the menu module must never reach into order's repository layer. */
    @ArchTest
    static final ArchRule menu_does_not_import_order_repository =
            noClasses()
                    .that().resideInAPackage("lk.qrmenu.menu..")
                    .should().dependOnClassesThat().resideInAPackage("lk.qrmenu.order.repository..")
                    .because("Modules talk only through service surfaces, never into another module's repository.");

    /** Generalised: no module may import another module's {@code controller} or {@code repository}.
     *  Allowed cross-module targets are {@code service} and {@code dto} (plus {@code shared..}). */
    @ArchTest
    static final ArchRule modules_only_cross_via_service_or_dto =
            classes()
                    .that().resideInAnyPackage(
                            "lk.qrmenu.auth..", "lk.qrmenu.tenant..", "lk.qrmenu.restaurant..",
                            "lk.qrmenu.menu..", "lk.qrmenu.table..", "lk.qrmenu.dining..",
                            "lk.qrmenu.cart..", "lk.qrmenu.order..", "lk.qrmenu.payment..",
                            "lk.qrmenu.review..", "lk.qrmenu.notification..", "lk.qrmenu.subscription..",
                            "lk.qrmenu.analytics..", "lk.qrmenu.platformadmin..")
                    .should(new ArchCondition<JavaClass>("not depend on another module's controller or repository") {
                        @Override
                        public void check(JavaClass item, ConditionEvents events) {
                            String mine = moduleOf(item.getPackageName());
                            if (mine == null) return;
                            for (var dep : item.getDirectDependenciesFromSelf()) {
                                String pkg = dep.getTargetClass().getPackageName();
                                String theirs = moduleOf(pkg);
                                if (theirs == null || theirs.equals(mine)) continue;
                                if (pkg.contains(".controller") || pkg.contains(".repository")) {
                                    events.add(SimpleConditionEvent.violated(item,
                                            item.getFullName() + " reaches into " + pkg
                                                    + " — cross-module access is allowed only via .service / .dto"));
                                }
                            }
                        }
                    });

    private static String moduleOf(String packageName) {
        if (packageName == null) return null;
        if (!packageName.startsWith("lk.qrmenu.")) return null;
        String rest = packageName.substring("lk.qrmenu.".length());
        int dot = rest.indexOf('.');
        String mod = dot < 0 ? rest : rest.substring(0, dot);
        // 'shared' is explicitly cross-cutting and allowed everywhere.
        if ("shared".equals(mod)) return null;
        return mod;
    }
}
