package com.lombard.integration;
import com.lombard.model.Collateral;
import com.lombard.model.Loan;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.security.test.context.support.WithMockUser;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InventorySearchIntegrationTest extends IntegrationTestBase {

    private Loan second;

    @BeforeEach
    void setUp() {
        createDefaultData();
        loan.setStatus("На складе");
        second = stockItem("L101", "M101", "Альбом");
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void warehouseFiltersAndSortsMatchingItems() throws Exception {
        stockItem("L102", "M999", "Часы");
        checkInventory("/admin/warehouse", "number", loan, second);
        checkInventory("/admin/warehouse", "price", second, loan);
        checkInventory("/admin/warehouse", "item", second, loan);
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void shopListsMatchingStockByDatePriceOrName() throws Exception {
        stockItem("L102", "M999", "Часы");
        checkInventory("/shop/manage", "date_asc", second, loan);
        checkInventory("/shop/manage", "price_asc", second, loan);
        checkInventory("/shop/manage", "price_desc", loan, second);
        checkInventory("/shop/manage", "item", second, loan);
    }

    private void checkInventory(String url, String sort, Loan first, Loan last) throws Exception {
        mvc.perform(get(url).param("status", "На складе").param("query", "M10").param("sort", sort))
                .andExpect(status().isOk())
                .andExpect(model().attribute("loans", contains(first, last)));
    }

    @Test
    @WithMockUser(username = "admin", roles = "ADMIN")
    void collateralRegisterSortsItemsWithinTheRequestedStatus() throws Exception {
        Collateral item = second.getCollaterals().get(0);
        checkRegister("number", collateral, item);
        checkRegister("name", item, collateral);
        checkRegister("price", item, collateral);
    }

    private void checkRegister(String sort, Collateral first, Collateral last) throws Exception {
        mvc.perform(get("/collaterals").param("status", "На складе").param("sort", sort))
                .andExpect(status().isOk())
                .andExpect(model().attribute("collaterals", contains(first, last)));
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
