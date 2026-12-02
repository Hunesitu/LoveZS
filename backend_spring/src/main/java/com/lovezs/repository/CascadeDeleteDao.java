package com.lovezs.repository;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Reproduces Django's ORM Collector cascades for the relationships that
 * PostgreSQL itself declares as {@code NO ACTION}.
 *
 * <p>Django models mark these FKs as {@code on_delete=CASCADE}, so deleting a
 * diary / comment / photo silently removes dependent rows. JPA has no such
 * metadata on these entities (they are plain @Entity classes over an existing
 * schema), so without these explicit deletes the DELETE endpoints return HTTP
 * 500 with a foreign-key violation. Found by the pre-cutover CRUD rehearsal.
 *
 * <p>All statements participate in the caller's {@code @Transactional} and
 * therefore share the connection with the JPA delete that follows.
 */
@Repository
@RequiredArgsConstructor
public class CascadeDeleteDao {

    private final JdbcTemplate jdbc;

    /** Run before deleting a {@code lovezs_diary} row. */
    public void deleteDiaryDependents(Long diaryId) {
        // Notifications may reference either the diary directly or one of its comments.
        jdbc.update("delete from lovezs_notification where diary_id = ? "
                        + "or comment_id in (select id from lovezs_diarycomment where diary_id = ?)",
                diaryId, diaryId);
        // Single statement: also removes replies whose parent_id points at a deleted row.
        jdbc.update("delete from lovezs_diarycomment where diary_id = ?", diaryId);
        jdbc.update("delete from lovezs_diaryfavorite where diary_id = ?", diaryId);
        jdbc.update("delete from lovezs_diaryphoto where diary_id = ?", diaryId);
        jdbc.update("delete from lovezs_diarytag where diary_id = ?", diaryId);
    }

    /** Run before deleting one {@code lovezs_diarycomment} row. */
    public void deleteCommentDependents(Long commentId) {
        jdbc.update("delete from lovezs_notification where comment_id = ?", commentId);
        jdbc.update("delete from lovezs_diarycomment where parent_id = ?", commentId);
    }

    /** Run before deleting a {@code lovezs_photo} row. */
    public void deletePhotoDependents(Long photoId) {
        jdbc.update("delete from lovezs_diaryphoto where photo_id = ?", photoId);
    }
}
