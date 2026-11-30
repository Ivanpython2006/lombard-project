package com.lombard.integration;

import com.lombard.model.Collateral;
import com.lombard.model.Loan;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.security.test.context.support.WithMockUser;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InventorySearchIntegrationTest extends IntegrationTestBase {

    @ParameterizedTest
    @CsvSource({
            "/admin/warehouse, number, false",
            "/admin/warehouse, price, true",
            "/admin/warehouse, item, true",
            "/shop/manage, date_asc, true",
            "/shop/manage, price_asc, true",
            "/shop/manage, price_desc, false",
            "/shop/manage, item, true"
    })
    @WithMockUser(username = "admin", roles = "ADMIN")
    void filtersWarehouseInventoryAndOrdersResults(String url, String sort, boolean secondFirst) throws Exception {
        createDefaultData();
        loan.setStatus("На складе");
        Loan second = stockItem("L101", "M101", "Альбом");
        stockItem("L102", "M999", "Часы");

        mvc.perform(get(url).param("status", "На складе").param("query", "M10").param("sort", sort))
                .andExpect(status().isOk())
                .andExpect(model().attribute("totalItems", 2))
                .andExpect(model().attribute("loans", secondFirst ? contains(second, loan) : contains(loan, second)));
    }

    @ParameterizedTest
    @CsvSource({"number, false", "name, true", "price, true"})
    @WithMockUser(username = "admin", roles = "ADMIN")
    void collateralRegisterSortsItemsWithinTheRequestedStatus(String sort, boolean secondFirst) throws Exception {
        createDefaultData();
        loan.setStatus("На складе");
        Collateral second = stockItem("L101", "M101", "Альбом").getCollaterals().get(0);
        mvc.perform(get("/collaterals").param("status", "На складе").param("sort", sort))
                .andExpect(status().isOk())
                .andExpect(model().attribute("collaterals",
                        secondFirst ? contains(second, collateral) : contains(collateral, second)));
    }

    private Loan stockItem(String number, String itemNumber, String name) {
        Loan stock = new Loan();
        stock.setLoanNumber(number);
        stock.setClient(client);
        stock.setAmount(BigDecimal.TEN);
        stock.setCreatedDate(LocalDate.now().minusDays(1));
        stock.setStatus("На складе");
        loanRepository.save(stock);
        Collateral item = new Collateral(name, "Комплект", new BigDecimal("1000"));
        item.setLoan(stock);
        item.setItemNumber(itemNumber);
        collateralRepository.save(item);
        stock.getCollaterals().add(item);
        return stock;
    }
}
