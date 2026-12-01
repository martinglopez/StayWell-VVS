package com.staywell.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTag;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

@AnalyzeClasses(packages = "com.staywell", importOptions = ImportOption.DoNotIncludeTests.class)
public class LayeredArchitectureTest {

	/*
	 * BUG-01 (ver BUGS.md): LoginController accede directamente a AdminDao,
	 * CustomerDao y HotelDao, saltándose la capa de servicios.
	 * Etiquetado como "bug" para excluirlo del build normal; se ejecuta con
	 * mvn test -Dgroups=bug -DexcludedTestGroups=none
	 */
	@ArchTag("bug")
	@ArchTest
	static final ArchRule controllersServicesAndRepositoriesRespectTheirLayers = layeredArchitecture()
			.consideringOnlyDependenciesInLayers()
			.layer("Controllers").definedBy("com.staywell.controller..")
			.layer("Services").definedBy("com.staywell.service..")
			.layer("Repositories").definedBy("com.staywell.repository..")

			.whereLayer("Controllers").mayNotBeAccessedByAnyLayer()
			.whereLayer("Services").mayOnlyBeAccessedByLayers("Controllers")
			.whereLayer("Repositories").mayOnlyBeAccessedByLayers("Services");
}
