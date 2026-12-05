package com.lombard.integration;
import java.util.List;
import org.springframework.security.test.context.support.WithMockUser;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.*;

@WithMockUser(username = "admin", roles = "ADMIN")
class FileStorageServiceIntegrationTest extends IntegrationTestBase { // Интеграционные тесты сохранения фотографий на диск (папка из настроек тестов)

    @Test
    void invalidPhotoIsRejectedBeforeItIsAddedToTheCollateral() throws Exception {
        createDefaultData();
        MockMultipartFile broken = new MockMultipartFile("photos", "broken.jpg", "image/jpeg", new byte[]{1, 2, 3});
        mvc.perform(multipart("/collaterals/{id}/edit", collateral.getId()).file(broken).with(csrf())
                        .param("name", "Новое имя"))
                .andExpect(redirectedUrl("/collaterals/" + collateral.getId() + "/edit"))
                .andExpect(flash().attributeExists("error"));
        assertTrue(collateralRepository.findById(collateral.getId()).orElseThrow().getPhotoUrls().isEmpty());
    }
    @Test
    void collateralGalleryHonorsCapacityAndRemovesTheStoredImage() throws Exception {
        createDefaultData();
        MockMultipartFile photo = new MockMultipartFile("photos", "photo.jpg", "image/jpeg", realJpegBytes());
        var request = multipart("/collaterals/{id}/edit", collateral.getId());
        for (int i = 0; i < 11; i++) {
            request.file(photo);
        }
        try {
            mvc.perform(request.with(csrf()).param("name", "Камера").param("estimatedPrice", "45000"))
                    .andExpect(redirectedUrl("/collaterals")).andExpect(flash().attributeExists("success"));
            var urls = List.copyOf(collateral.getPhotoUrls());
            assertEquals("Камера", collateral.getName());
            assertEquals(10, urls.size());
            mvc.perform(multipart("/collaterals/{id}/edit", collateral.getId()).file(photo).with(csrf())
                            .param("name", "Камера"))
                    .andExpect(flash().attributeExists("error"));
            mvc.perform(post("/collaterals/{id}/photo/delete", collateral.getId()).with(csrf())
                            .param("photoUrl", urls.get(0)).param("returnTo", "/loans/" + loan.getId() + "/edit"))
                    .andExpect(redirectedUrl("/loans/" + loan.getId() + "/edit"));
            assertEquals(9, collateralRepository.findById(collateral.getId()).orElseThrow().getPhotoUrls().size());
        } finally {
            List.copyOf(collateral.getPhotoUrls()).forEach(fileStorageService::delete);
        }
    }

    private byte[] realJpegBytes() throws Exception {
        BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "jpg", out);
        return out.toByteArray();
    }
}
