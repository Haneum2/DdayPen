package com.ddaypen.note;

import com.ddaypen.common.ApiException;
import com.ddaypen.note.RuleMemoAnalyzer.Finding;
import com.ddaypen.note.RuleMemoAnalyzer.Item;
import com.ddaypen.subject.Exam;
import com.ddaypen.subject.Importance;
import com.ddaypen.subject.ScopeItem;
import com.ddaypen.subject.Subject;
import com.ddaypen.subject.SubjectService;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 메모 저장과 분석(AI·규칙). 분석 결과는 저장하지 않는다: 사용자가 확인해 범위 항목에 반영할 때만 바뀐다 */
@Service
public class NoteService {

    public enum Mode {
        AI,
        RULE
    }

    /** currentImportance: 지금 범위 항목의 중요도(화면에서 바뀌는 것만 보여 주기 위해) */
    public record FindingView(Long scopeItemId, String name, Importance currentImportance, Importance importance,
            List<String> evidence, String note) {
    }

    public record Analysis(Mode mode, List<FindingView> findings, List<String> unlinked) {
    }

    static final int MAX_NOTES_PER_SUBJECT = 50;

    private final ImportantNoteRepository notes;
    private final SubjectService subjects;
    private final AiMemoAnalyzer ai;
    private final MemoRules rules;

    public NoteService(ImportantNoteRepository notes, SubjectService subjects, AiMemoAnalyzer ai, MemoRules rules) {
        this.notes = notes;
        this.subjects = subjects;
        this.ai = ai;
        this.rules = rules;
    }

    @Transactional(readOnly = true)
    public List<ImportantNote> list(Long userId, Long subjectId) {
        subjects.get(userId, subjectId); // 남의 과목이면 404
        return notes.findAllBySubject(subjectId, userId);
    }

    @Transactional
    public ImportantNote create(Long userId, Long subjectId, String content) {
        subjects.get(userId, subjectId);
        if (notes.countBySubjectId(subjectId) >= MAX_NOTES_PER_SUBJECT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOO_MANY_NOTES", "메모는 과목당 50개까지 쓸 수 있어요.");
        }
        return notes.save(new ImportantNote(subjectId, content.trim()));
    }

    @Transactional
    public ImportantNote update(Long userId, Long noteId, String content) {
        ImportantNote note = find(userId, noteId);
        note.edit(content.trim());
        return note;
    }

    @Transactional
    public void delete(Long userId, Long noteId) {
        notes.delete(find(userId, noteId));
    }

    /** 과목의 메모 전체를 그 시험의 범위 항목과 맞춰 본다 */
    @Transactional(readOnly = true)
    public Analysis analyze(Long userId, Long subjectId, Mode mode) {
        Subject subject = subjects.get(userId, subjectId);
        Exam exam = subject.getExam();
        List<ScopeItem> scope = exam == null ? List.of() : exam.getScopeItems();
        if (scope.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_SCOPE_ITEMS", "과목 화면에서 시험 범위를 항목으로 먼저 나눠 주세요.");
        }
        List<ImportantNote> mine = notes.findAllBySubject(subjectId, userId);
        if (mine.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_NOTES", "분석할 메모가 없어요. 먼저 메모를 적어 주세요.");
        }
        String memo = mine.stream().map(ImportantNote::getContent).collect(Collectors.joining("\n"));
        List<Item> items = scope.stream().map(i -> new Item(i.getId(), i.getName())).toList();

        List<Finding> findings;
        List<String> unlinked;
        if (mode == Mode.RULE) {
            RuleMemoAnalyzer.Result result = RuleMemoAnalyzer.analyze(memo, items, rules.dictionary());
            findings = result.findings();
            unlinked = result.unlinked();
        } else {
            findings = ai.analyze(userId, memo, items); // 한도·꺼짐이면 선택지 응답이 그대로 나간다
            unlinked = List.of();
        }
        Map<Long, ScopeItem> byId = scope.stream().collect(Collectors.toMap(ScopeItem::getId, Function.identity()));
        List<FindingView> views = findings.stream()
                .map(f -> new FindingView(f.scopeItemId(), f.name(), byId.get(f.scopeItemId()).getImportance(),
                        f.importance(), f.evidence(), f.note()))
                .toList();
        return new Analysis(mode, views, unlinked);
    }

    private ImportantNote find(Long userId, Long noteId) {
        return notes.findMine(noteId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOTE_NOT_FOUND", "메모를 찾을 수 없어요."));
    }
}
