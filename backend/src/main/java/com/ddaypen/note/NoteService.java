package com.ddaypen.note;

import com.ddaypen.common.ApiException;
import com.ddaypen.exchange.ManualExchange;
import com.ddaypen.note.RuleMemoAnalyzer.Item;
import com.ddaypen.subject.Exam;
import com.ddaypen.subject.Importance;
import com.ddaypen.subject.ScopeItem;
import com.ddaypen.subject.ScopeSource;
import com.ddaypen.subject.Subject;
import com.ddaypen.subject.SubjectService;
import com.ddaypen.subject.SubjectService.ImportanceChange;
import com.ddaypen.subject.SubjectService.NewScopeItem;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * 메모 저장, 메모별 분석(AI·규칙), 사용자 확인 후 범위 항목 반영.
 * 분석 결과는 메모에 저장하지만 확인 전에는 범위 항목·일정에 반영하지 않는다.
 */
@Service
public class NoteService {

    /** AI: 본인 키·서비스 AI, RULE: 규칙, MY_AI: 사용자가 AI 채팅 앱에서 받은 답을 붙여 넣음(내 AI에 물어보기) */
    public enum Mode {
        AI,
        RULE,
        MY_AI
    }

    /** 확인 화면에서 사용자가 정한 값. items: 기존 항목의 중요도, newItems: 새로 만들 항목 */
    public record Confirmation(List<ItemDecision> items, List<NewItemDecision> newItems) {

        public Confirmation {
            items = items == null ? List.of() : items;
            newItems = newItems == null ? List.of() : newItems;
        }
    }

    public record ItemDecision(Long scopeItemId, Importance importance) {
    }

    /** fromAnalysis: 분석이 제안한 새 항목(AI)인지, 사용자가 직접 적은 항목인지 */
    public record NewItemDecision(String name, Importance importance, boolean fromAnalysis) {
    }

    static final int MAX_NOTES_PER_SUBJECT = 50;
    /** analysis_json 칸 길이(V8)보다 작게 */
    static final int MAX_ANALYSIS_JSON = 19_000;

    private final ImportantNoteRepository notes;
    private final SubjectService subjects;
    private final AiMemoAnalyzer ai;
    private final MemoRules rules;
    private final ObjectMapper json;
    private final ManualExchange exchange;
    private final MemoAnalysisTask task;

    public NoteService(ImportantNoteRepository notes, SubjectService subjects, AiMemoAnalyzer ai, MemoRules rules,
            ObjectMapper json, ManualExchange exchange, MemoAnalysisTask task) {
        this.notes = notes;
        this.subjects = subjects;
        this.ai = ai;
        this.rules = rules;
        this.json = json;
        this.exchange = exchange;
        this.task = task;
    }

    /**
     * 사용자가 확인한 메모 분석의 범위 항목별 출제 형태(일정 문구의 근거, 단계 B). 확실하지 않음·없음은 뺀다.
     * 같은 항목을 여러 메모가 말하면 나중에 확인한 것을 쓴다. 메모 원문은 돌려주지 않는다.
     */
    @Transactional(readOnly = true)
    public Map<Long, MemoAnalysis.Format> confirmedFormats(Long userId) {
        Map<Long, MemoAnalysis.Format> out = new java.util.HashMap<>();
        for (ImportantNote note : notes.findConfirmed(userId)) {
            analysisOf(note).ifPresent(a -> a.items().stream()
                    .filter(i -> i.scopeItemId() != null && i.examFormat() != null
                            && i.examFormat() != MemoAnalysis.Format.UNSURE)
                    .forEach(i -> out.put(i.scopeItemId(), i.examFormat())));
        }
        return out;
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

    /**
     * 메모 하나를 그 시험의 범위 항목과 맞춰 분석해 저장한다(확인 전 상태). 같은 입력으로 이미 분석했으면 AI를 다시 부르지 않는다.
     * AI가 실패하면(한도·형식 오류 등) 예외가 나가고, 메모의 이전 분석과 범위 항목은 그대로다.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public ImportantNote analyze(Long userId, Long noteId, Mode mode) {
        if (mode == Mode.MY_AI) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "내 AI의 답은 결과 가져오기로 넣어 주세요.");
        }
        ImportantNote note = find(userId, noteId);
        AiMemoAnalyzer.Input input = inputOf(userId, note);
        String hash = hash(mode, input);
        if (hash.equals(note.getAnalyzedHash())) {
            return note; // 같은 입력: 저장된 결과를 다시 쓴다(무료 한도를 아낀다)
        }
        MemoAnalysis result = mode == Mode.AI ? ai.analyze(userId, input) : rule(input);
        note.recordAnalysis(mode, json.writeValueAsString(result), hash);
        return note;
    }

    /** "내 AI에 물어보기" 1단계: 요청 ID를 발급하고 붙여 넣을 프롬프트를 만든다(저장·로그 없음) */
    @Transactional
    public ManualExchange.Issued exportPrompt(Long userId, Long noteId) {
        ImportantNote note = find(userId, noteId);
        return exchange.issue(userId, task, note.getId(), inputOf(userId, note));
    }

    /**
     * "내 AI에 물어보기" 3단계: 붙여 넣은 답을 모두 검증한 뒤 분석 결과(확인 전)로 저장한다.
     * 서비스 AI를 부르지 않아 한도·예산과 무관하다. 확인 전에는 범위 항목·일정에 반영하지 않는다.
     */
    @Transactional
    public ImportantNote importAnswer(Long userId, Long noteId, String pasted) {
        ImportantNote note = find(userId, noteId);
        AiMemoAnalyzer.Input input = inputOf(userId, note);
        MemoAnalysis result = exchange.accept(userId, task, note.getId(), input, pasted);
        String stored = json.writeValueAsString(result);
        if (stored.length() > MAX_ANALYSIS_JSON) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "PASTE_TOO_LONG", "결과가 너무 길어요. 근거 문장을 줄여 다시 받아 주세요.",
                    Map.of("problems", List.of()));
        }
        note.recordAnalysis(Mode.MY_AI, stored, hash(Mode.MY_AI, input));
        return note;
    }

    /** 사용자가 확인·수정한 값을 범위 항목에 반영하고 메모를 "확인됨"으로 둔다 */
    @Transactional
    public ImportantNote confirm(Long userId, Long noteId, Confirmation confirmation) {
        ImportantNote note = find(userId, noteId);
        MemoAnalysis analysis = analysisOf(note)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "NOT_ANALYZED", "먼저 메모를 분석해 주세요."));
        Subject subject = subjects.get(userId, note.getSubjectId());
        ScopeSource analysisSource = switch (note.getAnalysisMode()) {
            case AI -> ScopeSource.AI;
            case RULE -> ScopeSource.RULE;
            case MY_AI -> ScopeSource.MY_AI;
        };

        List<ImportanceChange> changes = new ArrayList<>();
        for (ItemDecision d : confirmation.items()) {
            if (d.scopeItemId() == null || d.importance() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "범위 항목과 중요도를 골라 주세요.");
            }
            // 분석이 제안한 값 그대로면 분석 방식, 사용자가 바꾼 값이면 직접 입력
            boolean suggested = analysis.items().stream()
                    .anyMatch(i -> d.scopeItemId().equals(i.scopeItemId()) && i.importance() == d.importance());
            changes.add(new ImportanceChange(d.scopeItemId(), d.importance(), suggested ? analysisSource : ScopeSource.MANUAL));
        }
        List<NewScopeItem> additions = new ArrayList<>();
        for (NewItemDecision d : confirmation.newItems()) {
            String name = d.name() == null ? "" : d.name().trim();
            if (name.isEmpty() || name.length() > 50 || d.importance() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", "새 범위 항목의 이름(50자까지)과 중요도를 정해 주세요.");
            }
            // AI가 메모에서 찾아 제안한 이름이면 출처 AI(내 AI면 MY_AI), 그 밖(직접 적은 항목)은 직접 입력
            boolean proposed = d.fromAnalysis() && analysis.items().stream()
                    .anyMatch(i -> i.newName() != null && RuleMemoAnalyzer.flat(i.newName()).equals(RuleMemoAnalyzer.flat(name)));
            ScopeSource proposedSource = analysisSource == ScopeSource.MY_AI ? ScopeSource.MY_AI : ScopeSource.AI;
            additions.add(new NewScopeItem(name, d.importance(), proposed ? proposedSource : ScopeSource.MANUAL));
        }
        subjects.applyConfirmedAnalysis(userId, subject.getId(), changes, additions);
        note.confirm();
        return note;
    }

    Optional<MemoAnalysis> analysisOf(ImportantNote note) {
        return note.getAnalysisJson() == null ? Optional.empty()
                : Optional.of(json.readValue(note.getAnalysisJson(), MemoAnalysis.class));
    }

    private MemoAnalysis rule(AiMemoAnalyzer.Input input) {
        RuleMemoAnalyzer.Result r = RuleMemoAnalyzer.analyze(input.memo(), input.items(), rules.dictionary());
        List<MemoAnalysis.Item> items = r.findings().stream()
                .map(f -> new MemoAnalysis.Item(f.scopeItemId(), null, f.importance(), f.examFormat(), f.evidence(), f.note()))
                .toList();
        // 규칙은 새 항목을 만들지 않는다: 범위에 없는 강조 문장은 질문으로만 보여 준다
        List<String> questions = r.unlinked().stream()
                .map(s -> "범위 항목에 없는 내용을 강조했어요: \"" + s + "\" 항목으로 추가할까요?").toList();
        return new MemoAnalysis(items, List.of(), questions);
    }

    /** 분석 입력: 과목명·시험 형태·범위 항목(ID 포함)·메모 원문. 범위 항목이 없으면 분석할 수 없다 */
    private AiMemoAnalyzer.Input inputOf(Long userId, ImportantNote note) {
        Subject subject = subjects.get(userId, note.getSubjectId());
        List<ScopeItem> scope = scopeOf(subject);
        if (scope.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NO_SCOPE_ITEMS", "과목 화면에서 시험 범위를 항목으로 먼저 나눠 주세요.");
        }
        List<Item> items = scope.stream().map(i -> new Item(i.getId(), i.getName())).toList();
        return new AiMemoAnalyzer.Input(subject.getName(), subject.getExamFormat().name(), items, note.getContent());
    }

    private static List<ScopeItem> scopeOf(Subject subject) {
        Exam exam = subject.getExam();
        return exam == null ? List.of() : exam.getScopeItems();
    }

    /** 분석 입력의 지문: 방식·과목·시험 형태·범위 항목·원문이 같으면 같은 결과로 본다 */
    static String hash(Mode mode, AiMemoAnalyzer.Input input) {
        String key = mode + "\n" + input.subject() + "\n" + input.examFormat() + "\n"
                + input.items().stream().map(i -> i.id() + ":" + i.name()).collect(Collectors.joining(",")) + "\n" + input.memo();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private ImportantNote find(Long userId, Long noteId) {
        return notes.findMine(noteId, userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOTE_NOT_FOUND", "메모를 찾을 수 없어요."));
    }
}
