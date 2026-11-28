package com.robertboothby.foxcloud.exporter.util.nio.files;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FilesWrapperTest {

    @Test
    void exposesEveryPublicStaticFilesMethodWithTheSameSignature() {
        Set<String> filesSignatures = Arrays.stream(Files.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()) && Modifier.isStatic(method.getModifiers()))
                .map(FilesWrapperTest::signature)
                .collect(Collectors.toCollection(TreeSet::new));
        Set<String> wrapperSignatures = Arrays.stream(FilesWrapper.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()) && Modifier.isAbstract(method.getModifiers()))
                .map(FilesWrapperTest::signature)
                .collect(Collectors.toCollection(TreeSet::new));

        assertEquals(filesSignatures, wrapperSignatures);
    }

    private static String signature(Method method) {
        return method.toGenericString()
                .replaceFirst("^public (static|abstract) ", "")
                .replace(method.getDeclaringClass().getName() + ".", "");
    }
}
