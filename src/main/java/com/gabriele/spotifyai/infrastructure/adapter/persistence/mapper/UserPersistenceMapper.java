package com.gabriele.spotifyai.infrastructure.adapter.persistence.mapper;

import com.gabriele.spotifyai.domain.user.OAuthToken;
import com.gabriele.spotifyai.domain.user.User;
import com.gabriele.spotifyai.domain.user.UserId;
import com.gabriele.spotifyai.infrastructure.adapter.persistence.entity.UserEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

/**
 * MapStruct mapper between User domain model and UserEntity.
 */
@Mapper(componentModel = "spring")
public interface UserPersistenceMapper {

    @Mapping(target = "id", source = "id", qualifiedByName = "userIdToUuid")
    @Mapping(target = "accessToken", source = "oauthToken.accessToken")
    @Mapping(target = "refreshToken", source = "oauthToken.refreshToken")
    @Mapping(target = "tokenExpiresAt", source = "oauthToken.expiresAt")
    @Mapping(target = "tokenType", source = "oauthToken.tokenType")
    @Mapping(target = "country", source = "country")
    @Mapping(target = "profileImageUrl", source = "profileImageUrl")
    UserEntity toEntity(User user);

    @Mapping(target = "id", source = "id", qualifiedByName = "uuidToUserId")
    @Mapping(target = "oauthToken", source = ".", qualifiedByName = "entityToToken")
    User toDomain(UserEntity entity);

    @Named("userIdToUuid")
    default java.util.UUID userIdToUuid(UserId userId) {
        return userId != null ? java.util.UUID.fromString(userId.value().value().toString()) : null;
    }

    @Named("uuidToUserId")
    default UserId uuidToUserId(java.util.UUID uuid) {
        return uuid != null ? UserId.of(uuid.toString()) : null;
    }

    @Named("entityToToken")
    default OAuthToken entityToToken(UserEntity entity) {
        if (entity == null) {
            return null;
        }
        return new OAuthToken(
                entity.getAccessToken(),
                entity.getRefreshToken(),
                entity.getTokenExpiresAt(),
                entity.getTokenType());
    }
}
