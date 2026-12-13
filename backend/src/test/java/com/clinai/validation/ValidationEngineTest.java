package com.clinai.validation;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class ValidationEngineTest {
 private final ValidationEngine engine=new ValidationEngine();
 @Test void passesValueWithinConfiguredRange(){
  var result=engine.evaluate(Map.of("ruleType","RANGE","minimum",10,"maximum",20),15.0);
  assertTrue(result.passed());
 }
 @Test void flagsValueBelowConfiguredRange(){
  var result=engine.evaluate(Map.of("ruleType","RANGE","minimum",10,"maximum",20),5.0);
  assertFalse(result.passed());
 }
 @Test void flagsMissingNumericValue(){
  var result=engine.evaluate(Map.of("ruleType","RANGE","minimum",10,"maximum",20),null);
  assertFalse(result.passed());
 }
 @Test void rejectsUnsupportedRuleType(){
  assertThrows(IllegalArgumentException.class,()->engine.evaluate(Map.of("ruleType","ML"),2.0));
 }
}
