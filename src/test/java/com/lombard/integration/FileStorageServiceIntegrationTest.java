package com.lombard.integration;

import java.util.List;
import java.util.Arrays;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import static org.junit.jupiter.api.Assertions.*;

// Интеграционные тесты сохранения фотографий на диск (папка из настроек тестов)
class FileStorageServiceIntegrationTest extends IntegrationTestBase {

    @Test
    void invalidPhotoIsRejectedBeforeItIsAddedToTheCollateral() {
        createDefaultData();
        MockMultipartFile broken = new MockMultipartFile("photos", "broken.jpg", "image/jpeg", new byte[]{1, 2, 3});
        assertThrows(IllegalArgumentException.class,
                () -> collateralService.appendPhotos(collateral, new MockMultipartFile[]{broken}, "gallery"));
        assertTrue(collateralRepository.findById(collateral.getId()).orElseThrow().getPhotoUrls().isEmpty());
    }
    @Test
    void collateralGalleryHonorsCapacityAndRemovesTheStoredImage() throws Exception {
        createDefaultData();
        MockMultipartFile photo = new MockMultipartFile("photos", "photo.jpg", "image/jpeg", realJpegBytes());
        MockMultipartFile[] upload = new MockMultipartFile[11];
        Arrays.fill(upload, photo);
        collateralService.appendPhotos(collateral, upload, "gallery");
        var urls = List.copyOf(collateral.getPhotoUrls());
        try {
            assertEquals(10, urls.size());
            assertThrows(IllegalArgumentException.class,
                    () -> collateralService.appendPhotos(collateral, upload, "gallery"));
            collateralService.removePhoto(collateral, urls.get(0));
            assertEquals(9, collateralRepository.findById(collateral.getId()).orElseThrow().getPhotoUrls().size());
        } finally {
            urls.forEach(fileStorageService::delete);
        }
    }

    private byte[] realJpegBytes() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }
}
