package com.clinai.validation;
import jakarta.validation.constraints.*;
import java.util.Map;
public record ValidationRuleRequest(@NotBlank @Size(max=80) String ruleCode,
 @NotBlank @Size(max=200) String name,@NotBlank String description,
 @NotBlank String ruleType,@NotBlank @Size(max=80) String observationCode,
 Double minimum,Double maximum,@NotBlank String severity) {
 public Map<String,Object> config(){return Map.of("ruleType",ruleType,"observationCode",observationCode,
   "minimum",minimum==null?Double.NEGATIVE_INFINITY:minimum,
   "maximum",maximum==null?Double.POSITIVE_INFINITY:maximum);}
}