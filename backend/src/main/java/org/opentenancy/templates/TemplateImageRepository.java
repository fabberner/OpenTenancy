package org.opentenancy.templates;

import static org.opentenancy.jooq.Tables.TEMPLATE_IMAGE;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.jooq.DSLContext;
import org.jooq.Record1;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Repository;

/** The image library of the current organization (requirement 055, decision 155). */
@Repository
class TemplateImageRepository {

    /** An image without its content. */
    record ImageInfo(long id, String name, String mediaType, int width, int height, int size, int version) {
    }

    private final DSLContext dsl;

    TemplateImageRepository(DSLContext dsl) {
        this.dsl = dsl;
    }

    List<ImageInfo> list() {
        return dsl.select(TEMPLATE_IMAGE.ID, TEMPLATE_IMAGE.NAME, TEMPLATE_IMAGE.MEDIA_TYPE, TEMPLATE_IMAGE.WIDTH,
                        TEMPLATE_IMAGE.HEIGHT, TEMPLATE_IMAGE.SIZE, TEMPLATE_IMAGE.VERSION)
                .from(TEMPLATE_IMAGE).orderBy(TEMPLATE_IMAGE.NAME)
                .fetch(r -> new ImageInfo(r.value1(), r.value2(), r.value3(), r.value4(), r.value5(), r.value6(),
                        r.value7()));
    }

    Optional<ImageInfo> find(long id) {
        return list().stream().filter(i -> i.id() == id).findFirst();
    }

    Optional<byte[]> content(long id) {
        return dsl.select(TEMPLATE_IMAGE.CONTENT).from(TEMPLATE_IMAGE).where(TEMPLATE_IMAGE.ID.eq(id))
                .fetchOptional(Record1::value1);
    }

    /** Media type and content by name, for the names asked for. */
    Map<String, Image> byNames(Collection<String> names) {
        if (names.isEmpty()) {
            return Map.of();
        }
        return dsl.select(TEMPLATE_IMAGE.NAME, TEMPLATE_IMAGE.MEDIA_TYPE, TEMPLATE_IMAGE.CONTENT)
                .from(TEMPLATE_IMAGE).where(TEMPLATE_IMAGE.NAME.in(names))
                .fetch(r -> new Image(r.value1(), r.value2(), r.value3())).stream()
                .collect(Collectors.toMap(Image::name, i -> i));
    }

    Optional<Image> byId(long id) {
        return dsl.select(TEMPLATE_IMAGE.NAME, TEMPLATE_IMAGE.MEDIA_TYPE, TEMPLATE_IMAGE.CONTENT)
                .from(TEMPLATE_IMAGE).where(TEMPLATE_IMAGE.ID.eq(id))
                .fetchOptional(r -> new Image(r.value1(), r.value2(), r.value3()));
    }

    record Image(String name, String mediaType, byte[] content) {

        @Override
        public String toString() {
            return "Image[" + name + ", " + content.length + " bytes]";
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Image i && i.name.equals(name);
        }

        @Override
        public int hashCode() {
            return name.hashCode();
        }
    }

    /** Number of images and their total size. */
    int[] usage() {
        var r = dsl.select(DSL.count(), DSL.coalesce(DSL.sum(TEMPLATE_IMAGE.SIZE), DSL.inline(java.math.BigDecimal.ZERO)))
                .from(TEMPLATE_IMAGE).fetchOne();
        return new int[] {r.value1(), r.value2().intValue()};
    }

    boolean nameTaken(String name, Long exceptId) {
        return dsl.fetchExists(TEMPLATE_IMAGE, TEMPLATE_IMAGE.NAME.eq(name)
                .and(exceptId == null ? DSL.noCondition() : TEMPLATE_IMAGE.ID.ne(exceptId)));
    }

    long insert(String name, ProcessedImage image) {
        return dsl.insertInto(TEMPLATE_IMAGE)
                .set(TEMPLATE_IMAGE.NAME, name)
                .set(TEMPLATE_IMAGE.MEDIA_TYPE, image.mediaType())
                .set(TEMPLATE_IMAGE.CONTENT, image.content())
                .set(TEMPLATE_IMAGE.WIDTH, image.width())
                .set(TEMPLATE_IMAGE.HEIGHT, image.height())
                .set(TEMPLATE_IMAGE.SIZE, image.content().length)
                .returning(TEMPLATE_IMAGE.ID).fetchOne().getId();
    }

    boolean rename(long id, int version, String name) {
        return dsl.update(TEMPLATE_IMAGE).set(TEMPLATE_IMAGE.NAME, name)
                .where(TEMPLATE_IMAGE.ID.eq(id), TEMPLATE_IMAGE.VERSION.eq(version)).execute() == 1;
    }

    boolean delete(long id, int version) {
        return dsl.deleteFrom(TEMPLATE_IMAGE)
                .where(TEMPLATE_IMAGE.ID.eq(id), TEMPLATE_IMAGE.VERSION.eq(version)).execute() == 1;
    }
}
