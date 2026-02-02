package test;

import org.adempiere.base.IProcessFactory;
import org.compiere.process.ProcessCall;
import org.osgi.service.component.annotations.Component;

@Component(service = IProcessFactory.class)
public class TestProcessFactory implements IProcessFactory {

    @Override
    public ProcessCall newProcessInstance(String className) {
        if ("test.CalculPrixProcess".equals(className)) {
            return new CalculPrixProcess();
        }
        if ("test.UpdateProductPrices".equals(className)) {
            return new UpdateProductPrices();
        }
        return null;
    }
}