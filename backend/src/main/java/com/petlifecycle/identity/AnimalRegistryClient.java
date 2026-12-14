package com.petlifecycle.identity;

import java.text.Normalizer;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

@Component
class AnimalRegistryClient {
    private static final DateTimeFormatter OWNER_BIRTH = DateTimeFormatter.ofPattern("yyMMdd");
    private final String key;
    private final RestClient client;

    @Autowired
    AnimalRegistryClient(@Value("${ANIMAL_REGISTRY_SERVICE_KEY:}") String key) {
        this(key, createClient());
    }

    AnimalRegistryClient(String key, RestClient client) {
        this.key = key;
        this.client = client;
    }

    RegistryAnimal lookup(String number, String ownerName, LocalDate ownerBirthDate) {
        if (key.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        try {
            var response = client.get()
                    .uri("/1543061/animalInfoSrvc_v3/animalInfo_v3?serviceKey={key}&dog_reg_no={number}&owner_nm={owner}&owner_birth={birth}&_type=json",
                            key, number, ownerName, ownerBirthDate.format(OWNER_BIRTH))
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null) throw upstreamError();
            var result = response.path("response");
            var resultCode = result.path("header").path("resultCode").asText();
            if ("03".equals(resultCode)) return null;
            if (!"00".equals(resultCode) && !"0".equals(resultCode)
                    && !"0000".equals(resultCode)) throw upstreamError();

            var body = result.path("body");
            var items = body.path("items");
            var item = body.path("item");
            if (item.isMissingNode()) item = items.path("item");
            if (item.isMissingNode()) item = items.isArray() ? items : body;
            if (item.isArray()) {
                for (var candidate : item) {
                    var animal = matchingAnimal(candidate, number, ownerName);
                    if (animal != null) return animal;
                }
                return null;
            }
            return matchingAnimal(item, number, ownerName);
        } catch (RestClientException exception) {
            throw upstreamError();
        }
    }

    private static RegistryAnimal matchingAnimal(JsonNode item, String number, String ownerName) {
        if (!number.equals(text(item, "dogRegNo", "dog_reg_no"))) return null;
        var registeredName = text(item, "ownerNm", "owner_nm", "ownerName", "owner_name");
        if (registeredName != null && !cleanName(ownerName).equals(cleanName(registeredName))) return null;
        return new RegistryAnimal(text(item, "dogNm"), date(text(item, "birthDt")),
                sex(text(item, "sexNm")), species(text(item, "upKindNm", "species", "upKindCd")),
                text(item, "kindNm"), neutered(text(item, "neuterYn")));
    }

    private static LocalDate date(String date) {
        if (date == null) return null;
        try {
            return date.length() == 8 ? LocalDate.parse(date, DateTimeFormatter.BASIC_ISO_DATE)
                    : LocalDate.parse(date);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private static String sex(String value) {
        return switch (value == null ? "" : value) {
            case "수컷", "M", "male" -> "male";
            case "암컷", "F", "female" -> "female";
            default -> null;
        };
    }

    private static String species(String value) {
        return switch (value == null ? "" : value) {
            case "개", "강아지", "dog", "417000" -> "dog";
            case "고양이", "cat", "422400" -> "cat";
            case "기타", "other", "429900" -> "other";
            default -> null;
        };
    }

    private static Boolean neutered(String value) {
        return switch (value == null ? "" : value) {
            case "Y", "중성", "중성화" -> true;
            case "N", "미중성", "미중성화" -> false;
            default -> null;
        };
    }

    record RegistryAnimal(String name, LocalDate birthDate, String sex, String species, String breed, Boolean neutered) {}

    private static String text(JsonNode item, String... names) {
        for (var name : names) {
            var value = item.path(name).asText("");
            if (!value.isBlank()) return value.strip();
        }
        return null;
    }

    private static String cleanName(String name) {
        return Normalizer.normalize(name.strip(), Normalizer.Form.NFC);
    }

    private static ResponseStatusException upstreamError() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY);
    }

    private static RestClient createClient() {
        var factory = new JdkClientHttpRequestFactory();
        factory.setReadTimeout(Duration.ofSeconds(8));
        return RestClient.builder().baseUrl("https://apis.data.go.kr").requestFactory(factory).build();
    }
}
