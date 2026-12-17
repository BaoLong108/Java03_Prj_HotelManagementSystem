package db.migration;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Objects;
import javax.imageio.ImageIO;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Seed only empty galleries. Existing uploads and their public URLs must survive the upgrade. */
public class V22__HotelRoomPhotos extends BaseJavaMigration {
    @Override
    public void migrate(Context context) throws Exception {
        try (var insert = context.getConnection().prepareStatement("""
                INSERT INTO room_type_images(room_type_id,sort_order,is_cover,content_type,image_data,width,height)
                SELECT t.id,0,true,'image/jpeg',?,?,? FROM room_types t
                WHERE t.code=? AND NOT EXISTS (SELECT 1 FROM room_type_images i WHERE i.room_type_id=t.id)
                """)) {
            for (var prefix : List.of("", "MK_", "HN_", "NT_", "VT_", "SG_")) {
                for (var category : List.of("STANDARD", "DELUXE", "FAMILY", "SUITE", "PENTHOUSE")) {
                    String code = prefix + category;
                    try (var stream = getClass().getResourceAsStream("/hotel-rooms/" + code + ".jpg")) {
                        byte[] data = Objects.requireNonNull(stream, code).readAllBytes();
                        var image = ImageIO.read(new ByteArrayInputStream(data));
                        insert.setBytes(1, data);
                        insert.setInt(2, image.getWidth());
                        insert.setInt(3, image.getHeight());
                        insert.setString(4, code);
                        insert.executeUpdate();
                    }
                }
            }
        }
    }
}
