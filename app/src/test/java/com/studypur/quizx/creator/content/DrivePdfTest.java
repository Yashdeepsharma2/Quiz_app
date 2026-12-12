package com.studypur.quizx.creator.content;

import org.junit.Test;
import static org.junit.Assert.*;

public class DrivePdfTest {
    private final String id = "1ABc_def-012345";
    private final String download = "https://drive.usercontent.google.com/download?export=download&id=" + id;

    @Test public void convertsFileLinksAndPreservesResourceKey() {
        for (String path : new String[]{"file/d/" + id + "/view?usp=sharing", "open?id=" + id,
                "file/u/0/d/" + id + "/preview", "uc?export=download&id=" + id}) {
            assertEquals(download, DrivePdf.downloadUrl("https://drive.google.com/" + path));
        }
        String key = "&resourcekey=0-Test_Key";
        assertEquals(download + key, DrivePdf.downloadUrl("https://drive.google.com/open?id=" + id + key));
        assertEquals(download + key, DrivePdf.downloadUrl(download + key));
    }

    @Test public void rejectsNonFileAndAmbiguousLinks() {
        for (String link : new String[]{"http://drive.google.com/open?id=" + id,
                "https://drive.google.com/drive/folders/" + id, "https://drive.google.com.example/open?id=" + id,
                "https://drive.google.com@evil.example/open?id=" + id, download + "&id=" + id,
                download + "&resourcekey=../bad", "https://drive.google.com/open?id=short", null}) {
            assertNull(DrivePdf.downloadUrl(link));
        }
    }
}
