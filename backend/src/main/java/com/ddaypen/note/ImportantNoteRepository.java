package com.ddaypen.note;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** 모든 조회는 과목 주인(userId) 조건을 건다: 다른 사용자의 메모는 "없는 것"과 같다 */
interface ImportantNoteRepository extends JpaRepository<ImportantNote, Long> {

    String MINE = "n.subjectId in (select s.id from Subject s where s.user.id = :userId)";

    @Query("select n from ImportantNote n where n.subjectId = :subjectId and " + MINE + " order by n.createdAt, n.id")
    List<ImportantNote> findAllBySubject(Long subjectId, Long userId);

    @Query("select n from ImportantNote n where n.id = :id and " + MINE)
    Optional<ImportantNote> findMine(Long id, Long userId);

    /** 확인한 메모 전체(일정 문구의 근거). 나중에 확인한 것이 뒤에 온다 */
    @Query("select n from ImportantNote n where n.analysisStatus = com.ddaypen.note.ImportantNote.Status.CONFIRMED and "
            + MINE + " order by n.confirmedAt, n.id")
    List<ImportantNote> findConfirmed(Long userId);

    long countBySubjectId(Long subjectId);
}
