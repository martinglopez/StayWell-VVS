package com.staywell.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTag;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.library.dependencies.SlicesRuleDefinition;

/**
 * Reglas estructurales adicionales (caja blanca, dinamicas sobre el bytecode
 * compilado). Cada regla comprueba un aspecto estructural distinto:
 * nomenclatura de repositorios, nomenclatura de implementaciones de
 * servicio, jerarquia de excepciones, acceso directo controlador->repositorio
 * y ciclos entre paquetes de primer nivel.
 */
@AnalyzeClasses(packages = "com.staywell", importOptions = ImportOption.DoNotIncludeTests.class)
public class DesignRulesTest {

	@ArchTest
	static final ArchRule repositoriesAreInterfacesNamedDao = classes()
			.that().resideInAPackage("..repository..")
			.should().beInterfaces()
			.andShould().haveSimpleNameEndingWith("Dao");

	@ArchTest
	static final ArchRule serviceImplClassesEndWithImplSuffix = classes()
			.that().resideInAPackage("..service.impl..")
			.should().haveSimpleNameEndingWith("Impl");

	@ArchTest
	static final ArchRule exceptionClassesExtendRuntimeException = classes()
			.that().haveSimpleNameEndingWith("Exception")
			.should().beAssignableTo(RuntimeException.class)
			.andShould().resideInAPackage("..exception..");

	/*
	 * BUG-01 (ver BUGS.md): mismo defecto que LayeredArchitectureTest, visto
	 * desde otro angulo (dependencia directa controlador->repositorio en vez
	 * de "capas"). LoginController accede a AdminDao/CustomerDao/HotelDao.
	 */
	@ArchTag("bug")
	@ArchTest
	static final ArchRule controllersDoNotDependOnRepositoriesDirectly = noClasses()
			.that().resideInAPackage("..controller..")
			.should().dependOnClassesThat().resideInAPackage("..repository..");

	/*
	 * BUG-03 (ver BUGS.md): varios DTOs de "dto.request"/"dto.response"
	 * referencian model.Address, y model.Reservation referencia dto.Payment
	 * (campo @Embeddable), lo que crea un ciclo dto<->model.
	 */
	@ArchTag("bug")
	@ArchTest
	static final ArchRule noCyclesBetweenTopLevelPackages = SlicesRuleDefinition.slices()
			.matching("com.staywell.(*)..")
			.should().beFreeOfCycles();
}
