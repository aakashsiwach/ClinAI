package com.clinai.validation;
import org.springframework.stereotype.Component;
import java.util.Map;
@Component
public class ValidationEngine {
 public Evaluation evaluate(Map<String,Object> config, Double value) {
  String type=String.valueOf(config.get("ruleType"));
  if(value==null)return new Evaluation(false,"Observation has no numeric value");
  if("RANGE".equals(type)){
   Object min=config.get("minimum"), max=config.get("maximum");
   double low=min instanceof Number n?n.doubleValue():Double.NEGATIVE_INFINITY;
   double high=max instanceof Number n?n.doubleValue():Double.POSITIVE_INFINITY;
   if(value<low||value>high)return new Evaluation(false,"Value is outside configured range ["+low+", "+high+"]");
   return new Evaluation(true,"Value is within configured range");
  }
  throw new IllegalArgumentException("Unsupported ruleType: "+type);
 }
 public record Evaluation(boolean passed,String message){}
}