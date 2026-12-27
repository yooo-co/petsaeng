package com.petlifecycle.pet;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** 보호자·가족에게 보여 주는 반려동물 프로필. */
record Pet(UUID id, String name, String species, LocalDate birthDate, boolean owned, String registrationNumber,
        String sex, String breed, Boolean neutered, UUID photoVersion, List<CareNotes.CareNote> careNotes,
        List<PetWeights.Weight> weights, boolean canManagePet) {

    /** owned, can_manage_pet 열을 포함한 pets 조회 결과를 읽는다. 특이사항과 몸무게는 비어 있으니 with로 채운다. */
    static Pet map(ResultSet row, int index) throws SQLException {
        return new Pet(row.getObject("id", UUID.class), row.getString("name"), row.getString("species"),
                row.getObject("birth_date", LocalDate.class), row.getBoolean("owned"), row.getString("registration_number"),
                row.getString("sex"), row.getString("breed"), row.getObject("neutered", Boolean.class),
                row.getObject("photo_version", UUID.class), List.of(), List.of(), row.getBoolean("can_manage_pet"));
    }

    Pet with(List<CareNotes.CareNote> notes, List<PetWeights.Weight> weights) {
        return new Pet(id, name, species, birthDate, owned, registrationNumber, sex, breed, neutered, photoVersion, notes,
                weights, canManagePet);
    }
}
