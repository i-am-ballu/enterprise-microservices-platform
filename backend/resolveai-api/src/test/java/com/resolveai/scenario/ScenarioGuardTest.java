package com.resolveai.scenario;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static com.resolveai.scenario.IsolatedScenarioIT.*;
import static org.junit.jupiter.api.Assertions.*;

class ScenarioGuardTest {
    private final String uuid = UUID.randomUUID().toString();
    private final String identity = uuid + "|13318|resolveai718|scenario_migrate@127.0.0.1|1|0";

    @Test
    void acceptsOnlyExplicitFreshScenario() {
        guard("SIMULATE_718", URL, "scenario_app", uuid, identity);
        assertThrows(IllegalStateException.class, () -> guard(null, URL, "scenario_app", uuid, identity));
    }

    @Test
    void rejectsAlternateDestinationsAndAccounts() {
        for (var url : new String[]{URL.replace("13318", "3306"), URL + "&allowMultiQueries=true",
                URL.replace("resolveai718", "resolveai_test_db")}) {
            assertThrows(IllegalStateException.class, () -> guard("SIMULATE_718", url, "scenario_app", uuid, identity));
        }
        assertThrows(IllegalStateException.class, () -> guard("SIMULATE_718", URL, "root", uuid, identity));
    }

    @Test
    void mismatchedServerNonemptySchemaOrDisabledConstraintsFailClosed() {
        for (var observed : new String[]{identity.replace(uuid, UUID.randomUUID().toString()),
                identity.replace("|1|0", "|1|20"), identity.replace("|1|0", "|0|0"),
                identity.replace("scenario_migrate", "root")}) {
            assertThrows(IllegalStateException.class, () -> guard("SIMULATE_718", URL, "scenario_app", uuid, observed));
        }
    }
}
