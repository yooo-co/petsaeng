package com.petlifecycle.pet;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.petlifecycle.pet.CareNotes.CareNote;
import com.petlifecycle.pet.CareNotes.CareNoteInput;
import com.petlifecycle.security.MemberPrincipal;

/** 특이사항 추가·수정·삭제. 그 반려동물을 관리할 수 있는 사람만 하고, 아니면 404. 조회는 수첩(PetNotebookController)에 함께 담긴다. */
@RestController
@RequestMapping("/api/pet-notebook")
class CareNoteController {

    private final CareNotes notes;
    private final PetAccess access;

    CareNoteController(CareNotes notes, PetAccess access) {
        this.notes = notes;
        this.access = access;
    }

    @PostMapping(value = "/pets/{petId}/care-notes", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    CareNote add(@PathVariable("petId") UUID petId, @RequestBody CareNoteInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, true);
        return notes.add(petId, input);
    }

    @PutMapping(value = "/care-notes/{noteId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    CareNote update(@PathVariable("noteId") UUID noteId, @RequestBody CareNoteInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        return notes.update(managed(noteId, member), input);
    }

    @DeleteMapping("/care-notes/{noteId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void delete(@PathVariable("noteId") UUID noteId, @AuthenticationPrincipal MemberPrincipal member) {
        notes.delete(managed(noteId, member).id());
    }

    private CareNote managed(UUID noteId, MemberPrincipal member) {
        var note = notes.find(noteId);
        access.requireManager(note.petId(), member, true);
        return note;
    }
}
