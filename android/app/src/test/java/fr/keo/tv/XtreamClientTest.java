package fr.keo.tv;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class XtreamClientTest {

    @Test
    public void parseJsonListHandlesArraysObjectsAndInvalidInput() {
        List<JsonObject> arr = XtreamClient.parseJsonList("[{\"name\":\"TF1\"},{\"name\":\"Arte\"}]");
        assertEquals(2, arr.size());
        assertEquals("TF1", arr.get(0).get("name").getAsString());

        List<JsonObject> mapObj = XtreamClient.parseJsonList("{\"1\":{\"name\":\"TF1\"},\"2\":{\"name\":\"M6\"}}");
        assertEquals(2, mapObj.size());

        assertTrue(XtreamClient.parseJsonList("").isEmpty());
        assertTrue(XtreamClient.parseJsonList(null).isEmpty());
        assertTrue(XtreamClient.parseJsonList("{invalid").isEmpty());
    }

    @Test
    public void optHelpersHandleNullsStringNumbersAndDefaults() {
        JsonObject obj = JsonParser.parseString("{\"title\":\"France 2\",\"num\":\"42\",\"empty\":null}").getAsJsonObject();

        assertEquals("France 2", XtreamClient.getOptString(obj, "title", "def"));
        assertEquals("def", XtreamClient.getOptString(obj, "empty", "def"));
        assertEquals("def", XtreamClient.getOptString(obj, "missing", "def"));
        assertEquals("def", XtreamClient.getOptString(null, "title", "def"));

        assertEquals(42, XtreamClient.getOptInt(obj, "num", -1));
        assertEquals(-1, XtreamClient.getOptInt(obj, "title", -1));
        assertEquals(-1, XtreamClient.getOptInt(obj, "empty", -1));
        assertEquals(-1, XtreamClient.getOptInt(null, "num", -1));
    }

    @Test
    public void detectResolutionRecognizesCommonStreamLabels() {
        assertEquals("4K", XtreamClient.detectResolution("FR | Canal+ 4K"));
        assertEquals("4K", XtreamClient.detectResolution("FR | BeIN Sports UHD"));
        assertEquals("FHD", XtreamClient.detectResolution("TF1 FHD"));
        assertEquals("FHD", XtreamClient.detectResolution("Arte 1080p"));
        assertEquals("HD", XtreamClient.detectResolution("M6 HD"));
        assertEquals("SD", XtreamClient.detectResolution("LCI SD"));
        assertEquals("HD", XtreamClient.detectResolution(null));
    }

    @Test
    public void separatorAndAdultCategoryDetection() {
        assertTrue(XtreamClient.isSeparatorChannel("--- SPORT ---"));
        assertTrue(XtreamClient.isSeparatorChannel("==== CINEMA ===="));
        assertTrue(XtreamClient.isSeparatorChannel(""));
        assertFalse(XtreamClient.isSeparatorChannel("TF1 HD"));

        assertTrue(XtreamClient.isAdultCategory("XXX Adults 18+"));
        assertTrue(XtreamClient.isAdultCategory("Bouquet Charme"));
        assertFalse(XtreamClient.isAdultCategory("Cinéma Famille"));
        assertFalse(XtreamClient.isAdultCategory(null));
    }
}
