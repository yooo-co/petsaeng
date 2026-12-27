package com.petlifecycle.pet;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.petlifecycle.security.MemberPrincipal;

@RestController
@RequestMapping("/api/pet-notebook/pets/{petId}")
class PetProfileController {
    private static final Set<String> PHOTO_FORMATS = Set.of("jpeg", "png");
    private static final int MAX_PIXELS = 16_000_000;
    private static final int PROFILE_PHOTO_SIZE = 640;

    private final JdbcTemplate database;
    private final PetAccess access;
    private final CareNotes careNotes;
    private final PetWeights weights;

    PetProfileController(JdbcTemplate database, PetAccess access, CareNotes careNotes, PetWeights weights) {
        this.database = database;
        this.access = access;
        this.careNotes = careNotes;
        this.weights = weights;
    }

    @PostMapping(value = "/profile", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    Pet update(@PathVariable("petId") UUID petId, @RequestPart("profile") ProfileInput input,
            @RequestPart(value = "photo", required = false) MultipartFile photo,
            @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, true);

        var hasPhoto = photo != null && !photo.isEmpty();
        var removePhoto = Boolean.TRUE.equals(input.removePhoto());
        if (hasPhoto && removePhoto) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }

        var image = hasPhoto ? readPhoto(photo) : null;
        database.update("UPDATE pets SET neutered = ? WHERE id = ?", input.neutered(), petId);
        if (image != null) {
            database.update("""
                    UPDATE pets SET photo_data = ?, photo_content_type = ?, photo_version = ?
                    WHERE id = ?
                    """, image.data(), image.contentType(), UUID.randomUUID(), petId);
        } else if (removePhoto) {
            database.update("""
                    UPDATE pets SET photo_data = NULL, photo_content_type = NULL, photo_version = NULL
                    WHERE id = ?
                    """, petId);
        }

        return database.queryForObject("""
                SELECT id, name, species, birth_date, owner_id = ? AS owned, registration_number,
                       sex, breed, neutered, photo_version, TRUE AS can_manage_pet
                FROM pets WHERE id = ?
                """, Pet::map, member.id(), petId).with(careNotes.of(petId), weights.of(petId));
    }

    @GetMapping("/photo")
    ResponseEntity<byte[]> photo(@PathVariable("petId") UUID petId, @AuthenticationPrincipal MemberPrincipal principal) {
        var member = principal.id();
        var image = database.query("""
                SELECT p.photo_data, p.photo_content_type FROM pets p
                LEFT JOIN pet_family_members family ON family.pet_id = p.id AND family.member_id = ?
                WHERE p.id = ? AND p.photo_data IS NOT NULL AND (p.owner_id = ? OR family.member_id IS NOT NULL)
                """, (row, index) -> new Photo(row.getBytes("photo_data"), row.getString("photo_content_type")),
                member, petId, member).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.contentType())).body(image.data());
    }

    private static Photo readPhoto(MultipartFile file) {
        try (var source = file.getInputStream(); var stream = ImageIO.createImageInputStream(source)) {
            if (stream == null) throw invalidPhoto();
            var readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw invalidPhoto();
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                var format = reader.getFormatName().toLowerCase(java.util.Locale.ROOT);
                var width = reader.getWidth(0);
                var height = reader.getHeight(0);
                if (!PHOTO_FORMATS.contains(format) || width < 1 || height < 1 || (long) width * height > MAX_PIXELS) {
                    throw invalidPhoto();
                }

                var scale = Math.min(1.0, (double) PROFILE_PHOTO_SIZE / Math.max(width, height));
                var image = reader.read(0);
                var resized = new BufferedImage(Math.max(1, (int) Math.round(width * scale)),
                        Math.max(1, (int) Math.round(height * scale)),
                        "png".equals(format) ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
                var graphics = resized.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    graphics.drawImage(image, 0, 0, resized.getWidth(), resized.getHeight(), null);
                } finally {
                    graphics.dispose();
                }
                var output = new ByteArrayOutputStream();
                if (!ImageIO.write(resized, format, output)) throw invalidPhoto();
                return new Photo(output.toByteArray(), "image/" + format);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException exception) {
            throw invalidPhoto();
        }
    }

    private static ResponseStatusException invalidPhoto() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    record ProfileInput(Boolean neutered, Boolean removePhoto) {}
    private record Photo(byte[] data, String contentType) {}
}
