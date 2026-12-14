package com.attendiq.config;

import com.attendiq.security.CustomUserDetailsService;
import com.attendiq.security.JwtService;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final AttendIQProperties properties;
    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;

    public WebSocketConfig(AttendIQProperties properties, JwtService jwtService,
                           CustomUserDetailsService userDetailsService) {
        this.properties = properties;
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/topic", "/queue");
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        String[] origins = java.util.Arrays.stream(properties.getFrontendUrl().split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
        registry.addEndpoint("/ws").setAllowedOrigins(origins);
        registry.addEndpoint("/ws-sockjs").setAllowedOrigins(origins).withSockJS();
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null || accessor.getCommand() == null) return message;
                if (StompCommand.CONNECT.equals(accessor.getCommand()) || StompCommand.STOMP.equals(accessor.getCommand())) {
                    String authorization = accessor.getFirstNativeHeader("Authorization");
                    if (authorization == null || !authorization.startsWith("Bearer ")) {
                        throw new AccessDeniedException("WebSocket authentication is required");
                    }
                    try {
                        var principal = userDetailsService.loadSessionUser(jwtService.parseClaims(authorization.substring(7).trim()));
                        if (!principal.isEnabled() || !principal.isAccountNonLocked() || principal.isMustChangePassword()) {
                            throw new AccessDeniedException("WebSocket account is not active");
                        }
                        accessor.setUser(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
                    } catch (RuntimeException exception) {
                        throw new AccessDeniedException("WebSocket authentication failed");
                    }
                } else if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
                    if (accessor.getUser() == null || !"/user/queue/notifications".equals(accessor.getDestination())) {
                        throw new AccessDeniedException("WebSocket destination is not allowed");
                    }
                } else if (StompCommand.SEND.equals(accessor.getCommand())) {
                    throw new AccessDeniedException("Client messages are disabled");
                }
                return message;
            }
        });
    }
}
