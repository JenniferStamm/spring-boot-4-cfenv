package com.example.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.pivotal.cfenv.core.CfEnv;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests newline handling across different layers of property access.
 *
 * This test demonstrates a regression in java-cfenv-boot 4.0.0 where
 * newline characters in VCAP_SERVICES credentials are corrupted to
 * literal 'n' characters when accessed via Spring's Environment.
 */
@SpringBootTest
class NewlineHandlingTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private Environment environment;

    @Value("${vcap.services.test-service.credentials.key:NOT_FOUND}")
    private String injectedKey;

    @Value("${vcap.services.test-service.credentials.simple:NOT_FOUND}")
    private String injectedSimple;

    private static String rawEnvKey;
    private static String cfEnvKey;

    @BeforeAll
    static void extractFromRawSources() throws Exception {
        // Layer 1: Raw environment variable parsing
        String vcapServices = System.getenv("VCAP_SERVICES");
        assertNotNull(vcapServices, "VCAP_SERVICES must be set");

        JsonNode root = MAPPER.readTree(vcapServices);
        JsonNode credentials = root.get("user-provided").get(0).get("credentials");
        rawEnvKey = credentials.get("key").asText();

        // Layer 2: CfEnv API
        CfEnv cfEnv = new CfEnv();
        cfEnvKey = cfEnv.findServiceByName("test-service")
                .getCredentials()
                .getString("key");
    }

    @Test
    void layer1_rawEnvironmentVariable_containsNewlines() {
        System.out.println("=== Layer 1: Raw VCAP_SERVICES ===");
        System.out.println("Key value: " + rawEnvKey);
        System.out.println("Contains actual newline (byte 10): " + rawEnvKey.contains("\n"));
        System.out.println("Byte at position 31: " + (int) rawEnvKey.charAt(31));

        assertTrue(rawEnvKey.contains("\n"),
            "Raw env should contain actual newlines");
        assertEquals(10, (int) rawEnvKey.charAt(31),
            "Byte 31 should be newline (10), not 'n' (110)");
    }

    @Test
    void layer2_cfEnvApi_containsNewlines() {
        System.out.println("=== Layer 2: CfEnv API ===");
        System.out.println("Key value: " + cfEnvKey);
        System.out.println("Contains actual newline (byte 10): " + cfEnvKey.contains("\n"));
        System.out.println("Byte at position 31: " + (int) cfEnvKey.charAt(31));

        assertTrue(cfEnvKey.contains("\n"),
            "CfEnv API should return actual newlines");
        assertEquals(10, (int) cfEnvKey.charAt(31),
            "Byte 31 should be newline (10), not 'n' (110)");
    }

    @Test
    void layer3_springEnvironment_containsNewlines() {
        String springKey = environment.getProperty("vcap.services.test-service.credentials.key");
        assertNotNull(springKey, "Spring Environment should resolve the property");

        System.out.println("=== Layer 3: Spring Environment ===");
        System.out.println("Key value: " + springKey);
        System.out.println("Contains actual newline (byte 10): " + springKey.contains("\n"));
        System.out.println("Byte at position 31: " + (int) springKey.charAt(31));

        assertTrue(springKey.contains("\n"),
            "Spring Environment should return actual newlines, but got literal backslash-n");
        assertEquals(10, (int) springKey.charAt(31),
            "Byte 31 should be newline (10), not 'n' (110). " +
            "This indicates the newline escape sequence was corrupted.");
    }

    @Test
    void layer4_valueInjection_containsNewlines() {
        assertNotEquals("NOT_FOUND", injectedKey, "@Value should resolve the property");

        System.out.println("=== Layer 4: @Value Injection ===");
        System.out.println("Key value: " + injectedKey);
        System.out.println("Contains actual newline (byte 10): " + injectedKey.contains("\n"));
        System.out.println("Byte at position 31: " + (int) injectedKey.charAt(31));

        assertTrue(injectedKey.contains("\n"),
            "@Value injection should return actual newlines, but got literal backslash-n");
        assertEquals(10, (int) injectedKey.charAt(31),
            "Byte 31 should be newline (10), not 'n' (110). " +
            "This indicates the newline escape sequence was corrupted.");
    }

    @Test
    void allLayers_shouldProduceIdenticalResults() {
        String springKey = environment.getProperty("vcap.services.test-service.credentials.key");

        System.out.println("=== Comparison ===");
        System.out.println("Raw env equals CfEnv: " + rawEnvKey.equals(cfEnvKey));
        System.out.println("CfEnv equals Spring: " + cfEnvKey.equals(springKey));
        System.out.println("Spring equals @Value: " + springKey.equals(injectedKey));

        assertEquals(rawEnvKey, cfEnvKey,
            "Raw env and CfEnv should be identical");
        assertEquals(cfEnvKey, springKey,
            "CfEnv and Spring Environment should be identical - " +
            "if this fails, java-cfenv-boot is corrupting newlines during property registration");
        assertEquals(springKey, injectedKey,
            "Spring Environment and @Value should be identical");
    }

    @Test
    void simpleValue_withoutNewlines_shouldWorkEverywhere() {
        // Sanity check: values without newlines should work fine
        String springSimple = environment.getProperty("vcap.services.test-service.credentials.simple");

        assertEquals("no-newlines-here", springSimple);
        assertEquals("no-newlines-here", injectedSimple);
    }
}
