package com.versestudio.imports.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import com.versestudio.imports.DiaroFixtures;
import com.versestudio.support.IntegrationTest;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

class DiaroImportIT extends IntegrationTest {

    private Session owner;
    private String marker;

    @BeforeEach
    void signIn() throws Exception {
        owner = signIn("10.0.2.1");
        marker = "d" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
    }

    private ResultActions upload(byte[] file, boolean dryRun) throws Exception {
        var request = multipart("/api/v1/imports/diaro")
                .file(new MockMultipartFile("file", "Diaro_backup.zip", "application/zip", file))
                .param("dryRun", String.valueOf(dryRun))
                .cookie(owner.session(), owner.csrf())
                .header("X-XSRF-TOKEN", owner.csrf().getValue());
        return mvc.perform(request);
    }

    private static DocumentContext json(ResultActions actions) throws Exception {
        return JsonPath.parse(actions.andReturn().getResponse().getContentAsString());
    }

    @Test
    void previewsThenImportsThenSkipsWhatWasAlreadyImported() throws Exception {
        byte[] backup = DiaroFixtures.zip(DiaroFixtures.xml(marker));

        DocumentContext preview = json(upload(backup, true).andExpect(status().isOk()));
        assertThat(preview.read("$.data.dryRun", Boolean.class)).isTrue();
        assertThat(preview.read("$.data.imported", Integer.class)).isEqualTo(3);
        assertThat(preview.read("$.data.skipped", Integer.class)).isEqualTo(3);
        assertThat(preview.read("$.data.items[*].action", List.class))
                .containsExactly("IMPORT", "IMPORT", "SKIP", "SKIP", "SKIP", "IMPORT");
        mvc.perform(owner.apply(get("/api/v1/poems").param("q", marker)))
                .andExpect(jsonPath("$.data.totalItems").value(0));

        DocumentContext result = json(upload(backup, false).andExpect(status().isOk()));
        assertThat(result.read("$.data.imported", Integer.class)).isEqualTo(3);
        String coldnessId = result.read("$.data.items[0].poemId");

        mvc.perform(owner.apply(get("/api/v1/poems/" + coldnessId)))
                .andExpect(jsonPath("$.data.title").value(marker + " Coldness"))
                .andExpect(jsonPath("$.data.status").value("FINISHED"))
                .andExpect(jsonPath("$.data.writtenAt").value("2023-07-25T21:14:31Z"))
                .andExpect(jsonPath("$.data.body").value("Cold wind & rain\nThrough the night\n\nStill here"));
        mvc.perform(owner.apply(get("/api/v1/poems").param("q", marker).param("sort", "written")))
                .andExpect(jsonPath("$.data.totalItems").value(3))
                .andExpect(jsonPath("$.data.items[0].language").value("hi"))
                .andExpect(jsonPath("$.data.items[2].title").value(marker + " Coldness"));

        // Trashed or not, an imported entry is never imported twice.
        mvc.perform(owner.apply(delete("/api/v1/poems/" + coldnessId))).andExpect(status().isNoContent());
        DocumentContext again = json(upload(backup, false).andExpect(status().isOk()));
        assertThat(again.read("$.data.imported", Integer.class)).isZero();
        assertThat(again.read("$.data.alreadyImported", Integer.class)).isEqualTo(3);
        assertThat(again.read("$.data.items[0].poemId", String.class)).isEqualTo(coldnessId);
    }

    @Test
    void explainsFilesItCannotRead() throws Exception {
        upload("htQsCPmrAi64E+fr9CTs6mbjvXpiODtz".getBytes(), true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMPORT_FILE"));
        upload(new byte[0], true)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_IMPORT_FILE"));
    }

    @Test
    void needsSessionAndCsrf() throws Exception {
        var noCsrf = multipart("/api/v1/imports/diaro")
                .file(new MockMultipartFile("file", "x.zip", "application/zip", new byte[] {1}))
                .cookie(owner.session());
        mvc.perform(noCsrf)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("CSRF_INVALID"));

        var anonymousCsrf = fetchCsrfCookie("10.0.2.2");
        mvc.perform(multipart("/api/v1/imports/diaro")
                        .file(new MockMultipartFile("file", "x.zip", "application/zip", new byte[] {1}))
                        .cookie(anonymousCsrf)
                        .header("X-XSRF-TOKEN", anonymousCsrf.getValue()))
                .andExpect(status().isUnauthorized());
    }
}
