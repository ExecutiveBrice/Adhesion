package com.wild.corp.adhesion.controllers;

import com.wild.corp.adhesion.repository.SectionRepository;
import com.wild.corp.adhesion.services.AdherentServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FileUploadControllerTest {

    @TempDir
    Path storageDirectory;
    private final AdherentServices adherents = mock(AdherentServices.class);
    private final SectionRepository sections = mock(SectionRepository.class);
    private final FileUploadController controller = new FileUploadController(adherents, sections);
    private final UsernamePasswordAuthenticationToken owner = actor("membre@example.test");

    @Test
    void savesAndReplacesAnAdherentDocument() throws Exception {
        ReflectionTestUtils.setField(controller, "imageStorageDir", storageDirectory);

        when(adherents.belongsToHousehold(42L, owner.getName())).thenReturn(true);
        controller.uploadFile(owner, "42", pdf("certificat.pdf", "premier contenu"));
        controller.uploadFile(owner, "42", pdf("certificat.pdf", "court"));

        Path savedDocument = storageDirectory.resolve("42/certificat.pdf");
        assertThat(Files.readString(savedDocument)).isEqualTo("court");
    }

    @Test
    void rejectsANonNumericAdherentIdAsABadRequest() {
        ReflectionTestUtils.setField(controller, "imageStorageDir", storageDirectory);

        assertThatThrownBy(() -> controller.uploadFile(owner, "undefined", pdf("certificat.pdf", "contenu")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void sectionManagersCanReadAnotherMembersDocumentsWithoutChangingThem() throws Exception {
        ReflectionTestUtils.setField(controller, "imageStorageDir", storageDirectory);
        when(adherents.belongsToHousehold(42L, owner.getName())).thenReturn(true);
        controller.uploadFile(owner, "42", pdf("certificat.pdf", "document"));
        var manager = actor("gestionnaire@example.test");
        when(sections.existsByReferents_Username(manager.getName())).thenReturn(true);

        assertThat(controller.allFilesName(manager, "42").getBody()).containsExactly("certificat.pdf");
        assertThat(controller.downloadFile(manager, "42", "certificat.pdf").getBody()).isNotBlank();
        assertThatThrownBy(() -> controller.deleteFile(manager, "42", "certificat.pdf"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> controller.allFilesName(actor("autre@example.test"), "42"))
                .isInstanceOf(AccessDeniedException.class);
    }

    private UsernamePasswordAuthenticationToken actor(String username) {
        return UsernamePasswordAuthenticationToken.authenticated(username, null,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
    }

    private MockMultipartFile pdf(String name, String content) {
        return new MockMultipartFile("file", name, "application/pdf", content.getBytes());
    }
}
