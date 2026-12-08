package com.szammam;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/** Module boundaries (#15): checked on the compiled main classes, no Spring context. */
class ArchitectureTest {

	private static final JavaClasses MAIN = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages("com.szammam");

	@Test
	void topLevelPackagesHaveNoCycles() {
		slices().matching("com.szammam.(*)..").should().beFreeOfCycles().check(MAIN);
	}

	/**
	 * security sits on top of identity: identity issues tokens through AccessTokenIssuer.
	 */
	@Test
	void identityDoesNotDependOnSecurity() {
		noClasses().that()
			.resideInAPackage("com.szammam.identity..")
			.should()
			.dependOnClassesThat()
			.resideInAPackage("com.szammam.security..")
			.check(MAIN);
	}

}
