package com.versestudio.imports.api;

import com.versestudio.auth.application.VerseUserPrincipal;
import com.versestudio.common.api.ApiResponse;
import com.versestudio.imports.application.DiaroImportService;
import com.versestudio.imports.application.InvalidBackupException;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Imports poems from other apps. Upload as multipart/form-data with the file in the "file" part. */
@RestController
@RequestMapping("/api/v1/imports")
public class ImportController {

    private final DiaroImportService diaro;

    public ImportController(DiaroImportService diaro) {
        this.diaro = diaro;
    }

    /** {@code dryRun=true} (the default) previews the import without saving anything. */
    @PostMapping(path = "/diaro", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<DiaroImportService.Report> diaro(@AuthenticationPrincipal VerseUserPrincipal owner,
                                                         @RequestPart("file") MultipartFile file,
                                                         @RequestParam(defaultValue = "true") boolean dryRun) {
        if (file.isEmpty()) {
            throw new InvalidBackupException("Choose a Diaro backup file to import.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new InvalidBackupException("The file couldn't be read. Try uploading it again.");
        }
        return ApiResponse.ok(diaro.importBackup(owner.id(), bytes, dryRun));
    }
}
