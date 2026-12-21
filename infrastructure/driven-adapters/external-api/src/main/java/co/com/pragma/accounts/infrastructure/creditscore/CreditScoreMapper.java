package co.com.pragma.accounts.infrastructure.creditscore;

import co.com.pragma.accounts.model.accounts.CreditScore;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface CreditScoreMapper {
    CreditScore toModel(CreditScoreDto dto);
}
