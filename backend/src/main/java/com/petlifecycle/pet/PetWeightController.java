package com.petlifecycle.pet;

import java.util.List;
import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.petlifecycle.pet.PetWeights.Weight;
import com.petlifecycle.pet.PetWeights.WeightInput;
import com.petlifecycle.security.MemberPrincipal;

/**
 * 몸무게 추가·수정·삭제. 그 반려동물을 관리할 수 있는 사람만 하고, 아니면 404. 조회는 수첩(PetNotebookController)에 함께 담긴다.
 * 바꾼 뒤에는 그 반려동물의 몸무게를 모두(최근 것부터) 돌려준다.
 */
@RestController
@RequestMapping("/api/pet-notebook")
class PetWeightController {

    private final PetWeights weights;
    private final PetAccess access;

    PetWeightController(PetWeights weights, PetAccess access) {
        this.weights = weights;
        this.access = access;
    }

    @PostMapping(value = "/pets/{petId}/weights", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    List<Weight> add(@PathVariable("petId") UUID petId, @RequestBody WeightInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        access.requireManager(petId, member, true);
        weights.add(petId, input);
        return weights.of(petId);
    }

    @PutMapping(value = "/weights/{weightId}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    List<Weight> update(@PathVariable("weightId") UUID weightId, @RequestBody WeightInput input,
            @AuthenticationPrincipal MemberPrincipal member) {
        var current = managed(weightId, member);
        weights.update(current, input);
        return weights.of(current.petId());
    }

    @DeleteMapping("/weights/{weightId}")
    @Transactional
    List<Weight> delete(@PathVariable("weightId") UUID weightId, @AuthenticationPrincipal MemberPrincipal member) {
        var current = managed(weightId, member);
        weights.delete(current.id());
        return weights.of(current.petId());
    }

    private Weight managed(UUID weightId, MemberPrincipal member) {
        var weight = weights.find(weightId);
        access.requireManager(weight.petId(), member, true);
        return weight;
    }
}
