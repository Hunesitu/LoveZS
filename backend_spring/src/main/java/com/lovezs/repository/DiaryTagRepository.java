package com.lovezs.repository;

import com.lovezs.entity.DiaryTag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface DiaryTagRepository extends JpaRepository<DiaryTag, Long> {

    List<DiaryTag> findByDiaryId(Long diaryId);

    void deleteByDiaryId(Long diaryId);

    boolean existsByDiaryIdAndTag(Long diaryId, String tag);

    @Query("select distinct t.tag from DiaryTag t order by t.tag")
    List<String> findDistinctTags();
}
