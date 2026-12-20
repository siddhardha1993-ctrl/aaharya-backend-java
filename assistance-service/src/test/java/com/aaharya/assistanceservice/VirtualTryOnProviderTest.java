package com.aaharya.assistanceservice;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class VirtualTryOnProviderTest {
    @Test
    void normalizesRemoteHttpUrlToHttpsAndStripsApiSuffix() {
        assertEquals("https://tryon.example.com/base", VirtualTryOnProvider.normalize("http://tryon.example.com/base/api/virtual-try-on/"));
    }

    @Test
    void preservesLocalPythonServiceUrlForDockerDevelopment() {
        assertEquals("http://host.docker.internal:8000", VirtualTryOnProvider.normalize("http://host.docker.internal:8000/api"));
    }

    @Test
    void acceptsOnlyValidSupportedImageSignatures() {
        assertTrue(VirtualTryOnProvider.validSignature(new byte[]{(byte)0xff,(byte)0xd8,(byte)0xff}, "image/jpeg"));
        assertFalse(VirtualTryOnProvider.validSignature(new byte[]{1,2,3}, "image/jpeg"));
        assertFalse(VirtualTryOnProvider.validSignature(new byte[]{1,2,3}, "image/gif"));
    }
}
